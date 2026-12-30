/**
 * AI 导购会话状态与发送逻辑（浮窗组件与对话页共用）。
 * 统一处理 sessionId 续接、降级标记与错误兜底，避免两处重复实现。
 */
import { computed, ref, toValue, watch, type MaybeRefOrGetter } from 'vue'
import { defineStore } from 'pinia'
import { useMemberStore } from '@/stores/member'
import { aiChatAPI, isAiBusinessError } from '@/apis/ai'
import { chatReply, type ChatMessage } from '@/utils/chat'
export type { ChatMessage } from '@/utils/chat'

// 浮窗与导购页共享会话。帮助入口的草稿、请求和上下文独立，均不持久化到设备。
const useConversation = defineStore('joy-conversation', () => createConversation(false))
const useHelpConversation = defineStore('joy-help-conversation', () => createConversation(true))

function createConversation(helpOnly: boolean) {
  const member = useMemberStore()
  let generation = 0
  const messages = ref<ChatMessage[]>([])
  const sessionId = ref<number>(0)
  const input = ref<string>('')
  const loading = ref<boolean>(false)
  const lastSource = ref<string>('')
  const lastDegraded = ref<boolean>(false)

  /** 发送一条问题；异常时追加降级气泡，绝不抛到页面 */
  const send = async (question: string): Promise<void> => {
    const text = (question || '').trim()
    if (!text || loading.value) {
      return
    }
    const current = generation
    messages.value.push({ role: 'user', content: text, items: [] })
    input.value = ''
    loading.value = true
    try {
      const res = await aiChatAPI({
        sessionId: sessionId.value || undefined,
        memberId: 0,
        question: text,
        topN: 3,
        ...(helpOnly ? { helpOnly: true } : {}),
      })
      if (generation !== current) return
      sessionId.value = Number(res.sessionId || 0)
      lastSource.value = res.source || ''
      lastDegraded.value = Boolean(res.degraded)
      messages.value.push(chatReply(res, text, helpOnly))
    } catch (e) {
      if (generation !== current) return
      lastSource.value = ''
      // 后端已明确回业务错误（限流 10003 / 空问题 10004 / 参数非法 10005）：
      // 直接展示后端提示与码，不伪装成「服务不可用」，避免演示时看不到限流与双轨错误码。
      if (isAiBusinessError(e)) {
        lastDegraded.value = true
        messages.value.push({
          role: 'assistant',
          content: `${e.message}（${e.code}）`,
          items: [],
          degraded: true,
          source: `ai_business_error:${e.code}`,
        })
      } else {
        lastDegraded.value = true
        messages.value.push({
          role: 'assistant',
          content: helpOnly
            ? '暂时无法连接 AI 助手，请稍后重试，或在帮助中心查看常见问题。'
            : '暂时无法连接导购，请稍后重试。你也可以直接搜索商品。',
          items: [],
          degraded: true,
          source: 'frontend_fallback',
        })
      }
    } finally {
      if (generation === current) loading.value = false
    }
  }

  /** 开启新会话 */
  const reset = (): void => {
    generation++
    loading.value = false
    messages.value = []
    sessionId.value = 0
    input.value = ''
    lastSource.value = ''
    lastDegraded.value = false
  }

  watch(() => member.memberInfo?.id, reset, { flush: 'sync' })
  return {
    messages,
    sessionId,
    input,
    loading,
    lastSource,
    lastDegraded,
    send,
    reset,
  }
}

export function useAiChat(helpOnly: MaybeRefOrGetter<boolean> = false) {
  const shopping = useConversation()
  const support = useHelpConversation()
  // onLoad 解析参数后再决定当前页面使用的会话，不修改其他页面的模式。
  const active = computed(() => (toValue(helpOnly) ? support : shopping))
  return {
    messages: computed(() => active.value.messages),
    sessionId: computed(() => active.value.sessionId),
    loading: computed(() => active.value.loading),
    lastSource: computed(() => active.value.lastSource),
    lastDegraded: computed(() => active.value.lastDegraded),
    input: computed({
      get: () => active.value.input,
      set: (value: string) => {
        active.value.input = value
      },
    }),
    send: (question: string) => active.value.send(question),
    reset: () => active.value.reset(),
  }
}
