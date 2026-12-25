/**
 * AI 导购会话状态与发送逻辑（浮窗组件与对话页共用）。
 * 统一处理 sessionId 续接、降级标记与错误兜底，避免两处重复实现。
 */
import { ref } from 'vue'
import { aiChatAPI, isAiBusinessError } from '@/apis/ai'
import type { RecommendItem } from '@/apis/ai'

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  items: RecommendItem[]
  source?: string
  degraded?: boolean
  requestId?: string
}

const GREETING =
  '您好，我是 AI 导购助手～可以告诉我预算和使用场景，例如「2000 元以内拍照手机」，我会为您推荐商品。'

export const useAiChat = () => {
  const messages = ref<ChatMessage[]>([
    { role: 'assistant', content: GREETING, items: [], degraded: false },
  ])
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
      sessionId.value = Number(res.sessionId || 0)
      lastSource.value = res.source || ''
      lastDegraded.value = Boolean(res.degraded)
      messages.value.push({
        role: 'assistant',
        content: res.answer || '已为您完成检索。',
        items: Array.isArray(res.items) ? res.items : [],
        source: res.source,
        degraded: res.degraded,
        requestId: res.requestId,
      })
    } catch (e) {
      // 后端已明确回业务错误（限流 10003 / 空问题 10004 / 参数非法 10005）：
      // 直接展示后端提示与码，不伪装成「服务不可用」，避免演示时看不到限流与双轨错误码。
      if (isAiBusinessError(e)) {
        lastDegraded.value = true
        messages.value.push({
          role: 'assistant',
          content: `${e.message}（code=${e.code}）`,
          items: [],
          degraded: true,
          source: `ai_business_error:${e.code}`,
        })
      } else {
        lastDegraded.value = true
        messages.value.push({
          role: 'assistant',
          content: 'AI 导购服务暂时不可用（已降级），请稍后重试或检查 mall-ai(8083) 是否已启动。',
          items: [],
          degraded: true,
          source: 'frontend_fallback',
        })
      }
    } finally {
      loading.value = false
    }
  }

  /** 开启新会话 */
  const reset = (): void => {
    messages.value = [
      { role: 'assistant', content: GREETING, items: [], degraded: false },
    ]
    sessionId.value = 0
    input.value = ''
    lastSource.value = ''
    lastDegraded.value = false
  }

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
