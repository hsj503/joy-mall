/**
 * AI 导购会话状态与发送逻辑（浮窗组件与对话页共用）。
 * 统一处理 sessionId 续接、降级标记与错误兜底，避免两处重复实现。
 */
import { ref, watch } from 'vue'
import { defineStore, storeToRefs } from 'pinia'
import { useMemberStore } from '@/stores/member'
import { aiChatAPI, isAiBusinessError } from '@/apis/ai'
import type { RecommendItem } from '@/apis/ai'

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  items: RecommendItem[]
  source?: string
  provider?: string
  gatewaySource?: string
  searchSource?: string
  degraded?: boolean
  requestId?: string
  keyword?: string
}

// 仅在当前应用会话内共享，不持久化到设备。
const useConversation = defineStore('joy-conversation', () => {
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
      })
      if (generation !== current) return
      sessionId.value = Number(res.sessionId || 0)
      lastSource.value = res.source || ''
      lastDegraded.value = Boolean(res.degraded)
      messages.value.push({
        role: 'assistant',
        content: res.answer || '已为您完成检索。',
        items: Array.isArray(res.items) ? res.items : [],
        source: res.source,
        provider: res.provider,
        gatewaySource: res.gatewaySource,
        searchSource: res.searchSource,
        degraded: res.degraded,
        requestId: res.requestId,
        keyword: text,
      })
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
          content: '暂时无法连接导购，请稍后重试。你也可以直接搜索商品。',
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
})

export function useAiChat() {
  const store = useConversation()
  return { ...storeToRefs(store), send: store.send, reset: store.reset }
}
