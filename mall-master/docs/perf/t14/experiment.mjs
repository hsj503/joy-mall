import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'

// Use the image filenames as product IDs and the price column as a check on the demo data.
export const catalog = [...readFileSync(new URL('../../../../docs/catalog.md', import.meta.url), 'utf8')
  .matchAll(/\/catalog\/(\d+)\.webp\) \|[^|]+\|[^|]+\| ([\d,]+) \|/g)]
  .map(([, id, price]) => [Number(id), Number(price.replaceAll(',', ''))])
  .sort(([a], [b]) => a - b)
export const productIds = catalog.map(([id]) => id)
assert.equal(catalog.length, 38)
assert.equal(new Set(productIds).size, catalog.length)

export const digest = obj => createHash('sha256').update(JSON.stringify(obj)).digest('hex')
export const routes = ['es', 'hybrid']

// Independent of relevance labels. Keep the mix fixed across routes and concurrency levels.
export const prompts = [
  'iPhone 17e', '华为 Mate X7', 'AirPods Pro 3', 'MacBook Air',
  '手机', '平板电脑', '预算3000到5000元的手机', '地铁通勤想安静听歌',
].map((query, i) => ({ id: 'p' + (i + 1), query }))

export function schedule(mode, queries) {
  // Additional comparator using the weighted mall-search endpoint, no DB fallback.
  if (mode === 'standard') return [{ route: 'standard', clients: 1, round: 1, samples: queries }]
  if (mode === 'quality') {
    return routes.map(route => ({ route, clients: 1, round: 1, samples: queries }))
  }
  assert.equal(mode, 'load')
  const jobs = []
  for (const clients of [1, 4]) {
    // Round 0 primes both services. Alternate the order in measured rounds.
    for (let round = 0; round <= 3; round++) {
      for (const route of (round % 2 ? routes : [...routes].reverse())) {
        jobs.push({ route, clients, round, samples: Array.from(
          { length: round ? 64 : 8 }, (_, i) => prompts[(i + round) % prompts.length]) })
      }
    }
  }
  return jobs
}

export function validateResult(route, row) {
  const { ids, source, degraded, esCount, vectorCount } = row
  assert.ok(routes.includes(route) || route === 'standard')
  assert.ok(Array.isArray(ids) && ids.length <= 10 && ids.every(id => productIds.includes(id)))
  assert.equal(new Set(ids).size, ids.length)
  if (source === 'error') {
    assert.ok(['http', 'network', 'timeout', 'business', 'invalid'].includes(row.failure))
    assert.equal(ids.length, 0)
    return
  }
  if (route !== 'hybrid') {
    assert.equal(source, 'es')
    return
  }
  assert.ok([esCount, vectorCount].every(n => Number.isInteger(n) && n >= 0 && n <= 20))
  const expected = esCount ? (vectorCount ? 'both' : 'es')
    : vectorCount ? 'vector' : ids.length ? 'keyword_search' : 'empty_result'
  assert.equal(source, expected)
  assert.equal(degraded, source !== 'both')
  if (esCount || vectorCount) {
    assert.ok(ids.length >= Math.min(10, Math.max(esCount, vectorCount)))
    assert.ok(ids.length <= esCount + vectorCount)
  }
}

export function extractResult(route, query, data) {
  let row
  if (route !== 'hybrid') {
    assert.equal(data.pageNum, 0)
    assert.equal(data.pageSize, 10)
    assert.ok(Number.isSafeInteger(data.total) && data.total >= 0)
    assert.equal(data.list.length, Math.min(data.total, 10))
    row = { ids: data.list.map(item => item.id), source: 'es' }
  } else {
    assert.equal(data.keyword, query)
    assert.equal(data.rrfK, 60)
    const { source, esCount, vectorCount, degraded } = data
    row = { ids: data.items.map(item => item.skuId), source, esCount, vectorCount, degraded }
  }
  validateResult(route, row)
  return row
}

export function qdrantCount(metrics) {
  const rows = metrics.split('\n').filter(line =>
    line.startsWith('rest_responses_total{') && line.includes('method="POST"')
    && line.includes('endpoint="/collections/{collection_name}/points/query"') && line.includes('status="200"'))
  assert.ok(rows.length <= 1)
  // Qdrant omits a counter until the first successful query after process start.
  const raw = rows.length ? rows[0].slice(rows[0].lastIndexOf('}') + 1).trim() : '0'
  assert.ok(raw.length > 0)
  const n = Number(raw)
  assert.ok(Number.isSafeInteger(n) && n >= 0)
  return n
}

// The indexed query counters are checked independently of application source labels.
// A missing or extra call can signal a timeout, a mock or unrelated traffic.
export function validateBatch(batch, job) {
  const { route, clients, round, samples } = job
  assert.deepEqual([batch.route, batch.clients, batch.round], [route, clients, round])
  assert.equal(batch.rows.length, samples.length)
  assert.ok(Number.isFinite(batch.elapsedMs) && batch.elapsedMs > 0)
  let total = 0
  for (const [i, row] of batch.rows.entries()) {
    assert.equal(row.id, samples[i].id)
    assert.ok(Number.isFinite(row.ms) && row.ms >= 0 && row.ms <= batch.elapsedMs)
    total += row.ms
    validateResult(route, row)
  }
  assert.ok(total <= clients * batch.elapsedMs + samples.length * 0.001)
  // With no initial candidates, the hybrid route may fetch a second, unfiltered list.
  const poolReads = batch.rows.filter(r => r.source === 'keyword_search').length
  const empty = batch.rows.filter(r => r.source === 'empty_result').length
  const extra = batch.esQueries - samples.length
  assert.ok(Number.isSafeInteger(extra) && extra >= poolReads && extra <= poolReads + empty,
    'Unexpected ES query count')
  assert.equal(batch.qdrantQueries, route === 'hybrid' ? samples.length : 0, 'Unexpected Qdrant query count')
}
