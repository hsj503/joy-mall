import assert from 'node:assert/strict'
import test from 'node:test'
import { scoreQuality, validateQueries } from './quality.mjs'

const a = { id: 'a', group: 'category', query: '耳机', relevant: [1, 2, 3, 4], basis: '四款耳机' }
const b = { id: 'b', group: 'model', query: '耳机 B', relevant: [2], basis: '仅指定型号' }
const c = { id: 'c', group: 'negative', query: '冰箱', relevant: [], basis: '目录中没有冰箱' }
const row = { id: 'a', ids: [5, 1, 4], source: 'both' }
const ids = [1, 2, 3, 4, 5]

test('标注要有可复核的判断依据，相关商品须在目录中且不重复', () => {
  const queries = [a, b, c]
  assert.deepEqual(validateQueries(queries, ids), queries)
  assert.throws(() => validateQueries([], ids))
  assert.throws(() => validateQueries(queries, [1, '2']))
  for (const patch of [
    { id: a.id }, { id: '' }, { query: ' 耳机 ' }, { query: ' ' },
    { group: 'typo' }, { basis: ' ' }, { relevant: '1' }, { relevant: [] },
    { relevant: [1, 1] }, { relevant: [6] }, { relevant: [0] }, { relevant: [1.5] },
    { group: 'negative' },
  ]) {
    assert.throws(() => validateQueries([a, { ...b, ...patch }], ids))
  }
})

test('按 ID 配对，按问题宏平均，MRR 只取首个相关排名，负例另计', () => {
  const metrics = scoreQuality([a, b, c], [
    { id: 'b', ids: [2], source: 'es' },
    { id: 'c', ids: [], source: 'empty_result' },
    row,
  ])
  assert.deepEqual(metrics.overall, { count: 2, recallAt10: 0.75, hitAt10: 1, mrrAt10: 0.75, top1: 0.5 })
  assert.deepEqual(metrics.byGroup.category, { count: 1, recallAt10: 0.5, hitAt10: 1, mrrAt10: 0.5, top1: 0 })
  assert.deepEqual(metrics.byGroup.scenario, { count: 0, recallAt10: null, hitAt10: null, mrrAt10: null, top1: null })
  assert.deepEqual(metrics.negatives, { count: 1, correct: 1, rejectionRate: 1 })
})

test('第十位命中也计入，缺席的负例组无拒答率', () => {
  const metrics = scoreQuality([{ ...b, group: 'scenario' }], [
    { id: 'b', ids: [1, 3, 4, 5, 6, 7, 8, 9, 10, 2], source: 'vector' },
  ])
  assert.deepEqual(metrics.overall, { count: 1, recallAt10: 1, hitAt10: 1, mrrAt10: 0.1, top1: 0 })
  assert.deepEqual(metrics.byGroup.scenario, metrics.overall)
  assert.equal(metrics.negatives.rejectionRate, null)
})

test('热门兜底不计命中，错误与空结果保留在正例分母', () => {
  const metrics = scoreQuality([a, b, { ...a, id: 'd', query: '头戴耳机' }], [
    { ...row, source: 'keyword_search' },
    { id: 'b', ids: [], source: 'error' },
    { id: 'd', ids: [], source: 'empty_result' },
  ])
  assert.deepEqual(metrics.overall, { count: 3, recallAt10: 0, hitAt10: 0, mrrAt10: 0, top1: 0 })
})

test('仅成功且没有展示商品的负例计为正确拒答', () => {
  const rows = [
    { id: '1', ids: [], source: 'es' },
    { id: '2', ids: [], source: 'error' },
    { id: '3', ids: [1], source: 'keyword_search' },
    { id: '4', ids: [2], source: 'vector' },
  ]
  const metrics = scoreQuality(rows.map(({ id }) => ({ ...c, id, query: c.query + id })), rows)
  assert.equal(metrics.overall.count, 0)
  assert.deepEqual(metrics.negatives, { count: 4, correct: 1, rejectionRate: 0.25 })
})

test('重复、漏评、错配、无效来源或商品列表均拒绝评分', () => {
  assert.throws(() => scoreQuality([a, b], [row]))
  assert.throws(() => scoreQuality([a, b], [row, row]))
  assert.throws(() => scoreQuality([a, a], [row, row]))
  for (const patch of [
    { id: 'z' }, { source: 'unknown' }, { ids: undefined }, { ids: [1, 1] }, { ids: ['1'] },
    { ids: [0] }, { ids: [Number.MAX_SAFE_INTEGER + 1] }, { ids: Array.from({ length: 11 }, (_, i) => i + 1) },
  ]) {
    assert.throws(() => scoreQuality([a], [{ ...row, ...patch }]))
  }
})
