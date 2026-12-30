/**
 * AI 智能导购 / 混合检索 / 反馈 API 封装。
 *
 * 说明：mall-ai(8083) 与 mall-portal(8085) 是独立进程。
 * 默认直连 VITE_AI_API_BASE_URL（单独启动 mall-ai 即可全链路演示）；
 * 直连失败时自动降级到 mall-portal 的 /portal/ai/chat 聚合入口。
 */
import { http } from '@/utils/http'

const configuredBase = String(
  import.meta.env.VITE_AI_API_BASE_URL || import.meta.env.VITE_API_BASE_URL || ''
).replace(/\/$/, '')

// H5 开发环境使用同源代理，避免跨域预检和全局拦截器拼接 portal 前缀。
const AI_BASE_URL =
  import.meta.env.DEV &&
  typeof window !== 'undefined' &&
  ['/_mall-ai', 'http://localhost:8083', 'http://127.0.0.1:8083'].includes(configuredBase)
    ? window.location.origin + '/_mall-ai'
    : configuredBase

/** 后端 CommonResult 信封 */
interface AiEnvelope<T> {
  code: number
  message: string
  data: T
}

/** 推荐商品卡片（对应后端 RecommendItemDTO） */
export interface RecommendItem {
  skuId: number
  reason: string
  score: number
  name?: string
  price?: number
  pic?: string
  source?: string
}

/** 已发布的帮助文章，对话引用与帮助中心共用。 */
export interface HelpArticle {
  id: number
  title: string
  content: string
}

/** 智能导购响应（对应后端 AiChatResponse） */
export interface AiChatResponse {
  sessionId: number
  answer: string
  items: RecommendItem[]
  citations?: HelpArticle[]
  source: string
  degraded: boolean
  provider?: string
  gatewaySource?: string
  searchSource?: string
  requestId?: string
}

/** 智能导购请求（对应后端 AiChatRequest） */
export interface AiChatRequest {
  sessionId?: number
  memberId?: number
  question: string
  topN?: number
  helpOnly?: boolean
}

/** 混合检索单条命中 */
export interface HybridItem {
  skuId: number
  score: number
  source: string
  name?: string
  price?: number
  pic?: string
  reason?: string
}

/** 混合检索结果 */
export interface HybridSearchResult {
  keyword: string
  requestId: string
  items: HybridItem[]
  source: string
  degraded: boolean
  esCount: number
  vectorCount: number
  rrfK: number
  message: string
}

/** 检索反馈入参 */
export interface AiFeedbackPayload {
  skuId: number
  action: 'view' | 'cart' | 'buy'
  keyword?: string
  requestId?: string
  memberId?: number
  score?: number
}

interface AiRequestOptions {
  method: 'GET' | 'POST'
  data?: Record<string, any>
}

/** 后端 AiErrorCode 双轨数字码（A0001~ / A0003~ / A0004~ / A0005~ / A0006~） */
export const AI_BUSINESS_CODE = {
  PROVIDER_UNAVAILABLE: 10001,
  SCHEMA_INVALID: 10002,
  RATE_LIMITED: 10003,
  QUESTION_EMPTY: 10004,
  FEEDBACK_INVALID: 10005,
  FEEDBACK_FAILED: 10006,
} as const

/**
 * AI 业务错误：携带后端 CommonResult.code，便于前端按数字码精确识别。
 * business=true 表示后端已明确回错（限流/参数非法/写入失败），不应再降级到 portal；
 * business=false 表示网络或 HTTP 层失败，才走 portal 聚合兜底。
 */
export class AiApiError extends Error {
  readonly code: number
  readonly business: boolean

  constructor(code: number, message: string, business: boolean) {
    super(message)
    this.name = 'AiApiError'
    this.code = code
    this.business = business
  }
}

export const isAiBusinessError = (error: unknown): error is AiApiError =>
  error instanceof AiApiError && error.business

/** 直连 mall-ai 的轻量请求（不复用 http 拦截器，避免 baseURL 串到 portal） */
const aiRequest = <T>(path: string, options: AiRequestOptions): Promise<T> => {
  return new Promise<T>((resolve, reject) => {
    let url = AI_BASE_URL + path
    let data = options.data
    if (options.method === 'GET' && data) {
      const query = Object.entries(data)
        .filter(([, value]) => value !== undefined && value !== null)
        .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(String(value))}`)
        .join('&')
      if (query) {
        url += (url.includes('?') ? '&' : '?') + query
      }
      data = undefined
    }
    uni.request({
      url,
      method: options.method,
      data,
      header: { 'content-type': 'application/json' },
      timeout: 10000,
      success: (res) => {
        if (res.statusCode >= 200 && res.statusCode < 300) {
          const body = res.data as AiEnvelope<T>
          if (body && body.code === 200) {
            resolve(body.data)
          } else {
            // 后端业务码（10003 限流 / 10004 空问题 / 10005 参数非法 / 404 校验失败等）
            // 必须原样上抛，不能再被当作直连失败降级到 portal 而丢失提示。
            reject(new AiApiError(Number(body?.code || 0),
              body?.message || 'AI 服务返回异常', true))
          }
        } else {
          reject(new AiApiError(res.statusCode, `AI 服务 HTTP ${res.statusCode}`, false))
        }
      },
      fail: (err) => reject(new AiApiError(0, err?.errMsg || 'AI 服务网络异常', false)),
    })
  })
}

/** 智能导购对话：仅网络/HTTP 失败才降级到 mall-portal；业务错误直接上抛给 UI */
export const aiChatAPI = async (payload: AiChatRequest): Promise<AiChatResponse> => {
  try {
    return await aiRequest<AiChatResponse>('/ai/chat', {
      method: 'POST',
      data: { ...payload },
    })
  } catch (directError) {
    if (isAiBusinessError(directError)) {
      throw directError
    }
    const res = await http<AiChatResponse>({
      method: 'POST',
      url: '/portal/ai/chat',
      data: { ...payload },
    })
    return res.data
  }
}

export const getHelpArticlesAPI = () =>
  aiRequest<HelpArticle[]>('/ai/help/articles', { method: 'GET' })

/** ES + 向量 RRF 混合检索 */
export const hybridSearchAPI = (keyword: string, topN = 20, rrfK = 60) => {
  return aiRequest<HybridSearchResult>('/search/hybrid', {
    method: 'GET',
    data: { keyword, topN, rrfK },
  })
}

/** 反馈写入（best-effort，失败不影响主流程） */
export const aiFeedbackAPI = async (payload: AiFeedbackPayload): Promise<boolean> => {
  try {
    await aiRequest<boolean>('/ai/feedback', { method: 'POST', data: { ...payload } })
    return true
  } catch (e) {
    return false
  }
}

/** 查询会话历史消息 */
export const getAiSessionMessagesAPI = (sessionId: number) => {
  return aiRequest<any[]>(`/ai/session/${sessionId}/messages`, { method: 'GET' })
}

/** 新建会话 */
export const createAiSessionAPI = (memberId = 0) => {
  return aiRequest<number>('/ai/session/create', {
    method: 'POST',
    data: { memberId },
  })
}
