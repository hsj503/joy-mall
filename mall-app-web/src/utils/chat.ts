import type { AiChatResponse, HelpArticle, RecommendItem } from '@/apis/ai'

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  items: RecommendItem[]
  citations?: HelpArticle[]
  source?: string
  provider?: string
  gatewaySource?: string
  searchSource?: string
  degraded?: boolean
  requestId?: string
  keyword?: string
}

export function isHelpArticle(article: HelpArticle) {
  return (
    Number.isSafeInteger(article?.id) &&
    article.id > 0 &&
    typeof article.title === 'string' &&
    article.title.trim().length > 0 &&
    typeof article.content === 'string' &&
    article.content.trim().length > 0
  )
}

export function chatReply(res: AiChatResponse, question: string, helpOnly = false): ChatMessage {
  const { source, provider, gatewaySource, searchSource, degraded, requestId } = res
  const reply = { source, provider, gatewaySource, searchSource, degraded, requestId }
  // 只有商品回答携带 keyword，它会被用于商品召回查询和反馈。
  if (helpOnly || source === 'help' || source === 'help_unanswered') {
    const citations =
      source === 'help' && Array.isArray(res.citations) ? res.citations.filter(isHelpArticle) : []
    const answer = res.answer?.trim()
    const fallback = '帮助中心暂无可核实的说明，请向商家确认。'
    const content = citations.length || source === 'help_unanswered' ? answer : undefined
    return {
      ...reply,
      role: 'assistant',
      items: [],
      citations,
      content: content || citations[0]?.content || fallback,
    }
  }
  return {
    ...reply,
    role: 'assistant',
    content: res.answer || '已为您完成检索。',
    items: Array.isArray(res.items) ? res.items : [],
    keyword: question,
  }
}

const providerNames: Record<string, string> = {
  deepseek: 'DeepSeek',
  openai: 'OpenAI',
  anthropic: 'Claude',
  gemini: 'Gemini',
  qwen: '通义千问',
  glm: '智谱',
  moonshot: 'Kimi',
  doubao: '豆包',
  siliconflow: '硅基流动',
  'openai-compatible': '自定义模型',
  dify: 'Dify',
}

const sourceNames: Record<string, string> = {
  both: '混合检索',
  es: '关键词检索',
  vector: '向量检索',
  keyword_search: '关键词兜底',
  help_hybrid: '帮助中心混合检索',
  help_keyword: '帮助中心关键词检索',
  help_vector: '帮助中心语义检索',
}

export function describeSources(msg: ChatMessage) {
  const provider =
    msg.gatewaySource === 'provider' && msg.provider !== 'mock'
      ? providerNames[msg.provider || ''] || msg.provider || 'AI 模型'
      : ''
  const search = sourceNames[msg.searchSource || '']
  if (msg.citations) {
    const evidence = msg.citations.length ? search || '帮助中心' : '暂无可引用的帮助文章'
    return (provider || '本地答复') + ' · ' + evidence
  }
  if (msg.searchSource === 'empty_result' && !msg.items.length && msg.gatewaySource === 'local') {
    return '本地答复 · 暂无匹配商品'
  }
  if (!provider) {
    return (msg.degraded ? '降级检索' : '推荐来源') + ' · ' + msg.source
  }
  return provider + ' · ' + (msg.items.length ? search || '商品检索' : '暂无匹配商品')
}
