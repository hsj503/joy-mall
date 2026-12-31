import { test } from 'node:test'
import assert from 'node:assert/strict'
import { chatReply, describeSources } from '../src/utils/chat.ts'

const article = { id: 5, title: '怎样取消订单？', content: '在待付款订单中选择取消。' }
const response = {
  sessionId: 1,
  source: 'help',
  answer: '请查看待付款订单。',
  citations: [article],
  gatewaySource: 'local',
  provider: 'deepseek',
  searchSource: 'help_keyword',
  degraded: true,
  items: [{ skuId: 9, reason: '型号匹配', score: 1 }],
  requestId: 'request-1',
}

test('帮助回答保留原文和检索方式，不产生商品卡片、反馈或商品检索词', () => {
  const message = chatReply(response, '待付款的订单怎么取消？')
  assert.equal(message.content, response.answer)
  assert.deepEqual(message.citations, [article])
  assert.deepEqual(message.items, [])
  assert.equal(message.keyword, undefined)
  assert.equal(describeSources(message), '本地答复 · 帮助中心关键词检索')
})

test('模型回答标出实际提供方和帮助检索方式', () => {
  for (const [searchSource, expected] of [
    ['help_hybrid', '混合检索'],
    ['help_vector', '语义检索'],
  ]) {
    const message = chatReply({ ...response, gatewaySource: 'provider', searchSource }, '取消订单')
    assert.equal(describeSources(message), 'DeepSeek · 帮助中心' + expected)
  }
})

test('未命中帮助文章时只展示未命中提示，不展示意外返回的引用和商品', () => {
  const answer = '暂无相关说明，请向商家确认。'
  const message = chatReply(
    { ...response, source: 'help_unanswered', searchSource: 'help_none', answer },
    '退货运费谁承担？',
  )
  assert.equal(message.content, answer)
  assert.deepEqual(message.citations, [])
  assert.deepEqual(message.items, [])
  assert.equal(message.keyword, undefined)
  assert.equal(describeSources(message), '本地答复 · 暂无可引用的帮助文章')
})

test('帮助专用入口对没有售后关键词的问题也不显示商品或导购答复', () => {
  const message = chatReply(
    { ...response, source: 'both', searchSource: 'both', answer: '推荐这款商品。' },
    '可以吗？',
    true,
  )
  assert.deepEqual(message.citations, [])
  assert.deepEqual(message.items, [])
  assert.equal(message.keyword, undefined)
  assert.match(message.content, /暂无可核实/)
  assert.equal(describeSources(message), '本地答复 · 暂无可引用的帮助文章')
})

test('引用缺失或无效时不展示无依据的回答，回答为空时可直接阅读原文', () => {
  for (const citations of [
    undefined,
    [],
    [null, { ...article, id: -1 }, { ...article, title: '' }],
  ]) {
    const message = chatReply({ ...response, citations }, '取消订单')
    assert.deepEqual(message.citations, [])
    assert.match(message.content, /暂无可核实/)
  }
  assert.equal(chatReply({ ...response, answer: ' ' }, '取消订单').content, article.content)
})

test('无匹配结果时显示本地提示，不归因于生成模型', () => {
  const message = chatReply(
    { ...response, items: [], source: 'empty_result', searchSource: 'empty_result',
      provider: 'local', answer: '这次没有找到符合条件的商品。' },
    '没有匹配的商品',
  )
  assert.equal(describeSources(message), '本地答复 · 暂无匹配商品')
  assert.deepEqual(message.items, [])
})

test('购物对话保留商品、检索词和请求标识，空引用列表不触发帮助提示', () => {
  const message = chatReply(
    { ...response, source: 'both', searchSource: 'both', gatewaySource: 'provider', citations: [] },
    '无线耳机',
  )
  assert.deepEqual(message.items, response.items)
  assert.equal(message.keyword, '无线耳机')
  assert.equal(message.requestId, response.requestId)
  assert.equal(message.citations, undefined)
  assert.equal(describeSources(message), 'DeepSeek · 混合检索')
})
