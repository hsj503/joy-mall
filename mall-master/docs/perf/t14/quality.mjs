import assert from 'node:assert/strict'

const groups = ['model', 'category', 'scenario']
const retrieved = new Set(['both', 'es', 'vector'])
const sources = new Set([...retrieved, 'empty_result', 'keyword_search', 'error'])

function checkIds(ids, field) {
  assert.ok(Array.isArray(ids), field + ' 应为数组')
  for (const id of ids) assert.ok(Number.isSafeInteger(id) && id > 0, field + ' 含无效商品编号')
  assert.equal(new Set(ids).size, ids.length, field + ' 含重复商品编号')
}

function checkQueries(queries, catalog) {
  assert.ok(Array.isArray(queries) && queries.length > 0, '标注集不能为空')
  const keys = new Set()
  const texts = new Set()
  for (const { id, group, query, relevant, basis } of queries) {
    assert.ok(typeof id === 'string' && id.trim() && id === id.trim() && !keys.has(id), '标注 ID 无效或重复')
    assert.ok(typeof query === 'string' && query.trim() && !texts.has(query.trim()), id + ' 问题为空或重复')
    assert.ok(groups.includes(group) || group === 'negative', id + ' 分组无效')
    assert.ok(typeof basis === 'string' && basis.trim(), id + ' 缺少标注依据')
    checkIds(relevant, id + ' 相关商品')
    assert.equal(relevant.length === 0, group === 'negative', id + ' 仅负例的相关商品应为空')
    if (catalog) {
      for (const product of relevant) assert.ok(catalog.has(product), id + ' 引用了目录外商品 ' + product)
    }
    keys.add(id)
    texts.add(query.trim())
  }
}

export function validateQueries(queries, catalogIds) {
  checkIds(catalogIds, '商品目录')
  checkQueries(queries, new Set(catalogIds))
  return queries
}

function summarize(scores) {
  const count = scores.length
  const mean = (key) => count ? scores.reduce((sum, score) => sum + score[key], 0) / count : null
  return {
    count,
    recallAt10: mean('recall'),
    hitAt10: mean('hit'),
    mrrAt10: mean('rr'),
    top1: mean('top1'),
  }
}

// 每条问题权重相同。失败请求也必须提供一条 source=error 的记录。
export function scoreQuality(queries, rows) {
  checkQueries(queries)
  assert.ok(Array.isArray(rows) && rows.length === queries.length, '结果数量与标注集不一致')
  const results = new Map()
  for (const row of rows) {
    const { id, ids, source } = row
    assert.ok(!results.has(id), '重复结果 ' + id)
    assert.ok(sources.has(source), id + ' 来源无效')
    checkIds(ids, id + ' 返回商品')
    assert.ok(ids.length <= 10, id + ' 返回商品超过 10 条')
    results.set(id, row)
  }

  const positives = []
  let count = 0
  let correct = 0
  for (const { id, group, relevant } of queries) {
    assert.ok(results.has(id), '缺少结果 ' + id)
    const { ids, source } = results.get(id)
    if (group === 'negative') {
      count++
      if (source !== 'error' && ids.length === 0) correct++
      continue
    }
    // 热门兜底即使恰好展示了目标商品，也没有召回贡献。
    const ranked = retrieved.has(source) ? ids : []
    const hits = ranked.filter((product) => relevant.includes(product))
    const rank = ranked.indexOf(hits[0]) + 1
    positives.push({
      group,
      recall: hits.length / relevant.length,
      hit: Number(rank > 0),
      rr: rank ? 1 / rank : 0,
      top1: Number(rank === 1),
    })
  }

  return {
    overall: summarize(positives),
    byGroup: Object.fromEntries(groups.map((group) => [group, summarize(positives.filter((q) => q.group === group))])),
    negatives: { count, correct, rejectionRate: count ? correct / count : null },
  }
}
