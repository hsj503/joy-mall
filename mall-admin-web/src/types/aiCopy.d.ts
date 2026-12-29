/** AI 文案生成请求 */
export type AiCopyRequest = {
  skuId: number
  type: 'title' | 'subtitle' | 'detail' | 'script'
  extra?: string
}

/** AI 文案生成响应 */
export type AiCopyResponse = {
  text: string
  provider: string
  degraded: boolean
  source: string
  editable: boolean
}
