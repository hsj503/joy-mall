import assert from 'node:assert/strict'

const sources = new Set(['es', 'both', 'vector', 'keyword_search', 'empty_result', 'error'])
const counters = ['count', 'errors', 'vectorHits', 'degraded']
const rates = ['validQps', 'p50Ms', 'p95Ms', 'p99Ms']
const nonnegative = n => Number.isFinite(n) && n >= 0
const count = n => Number.isSafeInteger(n) && n >= 0

function percentile(sorted, fraction) {
  const k = (sorted.length - 1) * fraction
  const lo = Math.floor(k)
  return sorted[lo] + (k - lo) * (sorted[Math.ceil(k)] - sorted[lo])
}

// 错误请求的耗时也进入分位数，只有有效吞吐量扣除错误请求。
export function summarizeBatch({ elapsedMs, rows }) {
  assert.ok(Number.isFinite(elapsedMs) && elapsedMs > 0)
  assert.ok(Array.isArray(rows) && rows.length > 0)
  const totals = {}
  let vectorHits = 0
  let degraded = 0
  const times = []
  for (const row of rows) {
    assert.ok(nonnegative(row.ms) && row.ms <= elapsedMs)
    assert.ok(sources.has(row.source))
    assert.ok(row.vectorCount === undefined || count(row.vectorCount))
    assert.ok(row.esCount === undefined || count(row.esCount))
    assert.ok(row.degraded === undefined || typeof row.degraded === 'boolean')
    totals[row.source] = (totals[row.source] ?? 0) + 1
    if (row.vectorCount > 0) vectorHits++
    if (row.degraded === true) degraded++
    times.push(row.ms)
  }
  times.sort((a, b) => a - b)
  const errors = totals.error ?? 0
  return {
    count: rows.length,
    errors,
    validQps: (rows.length - errors) * 1000 / elapsedMs,
    p50Ms: percentile(times, 0.5),
    p95Ms: percentile(times, 0.95),
    p99Ms: percentile(times, 0.99),
    sources: totals,
    vectorHits,
    degraded,
  }
}

// 计数覆盖全部正式轮次。每项速率和分位数分别取轮次中位数，不合并样本。
export function medianRounds(stats) {
  assert.ok(Array.isArray(stats) && stats.length > 0)
  const result = { sources: {} }
  for (const batch of stats) {
    assert.ok(batch.count > 0 && counters.every(k => count(batch[k]) && batch[k] <= batch.count))
    assert.ok(rates.every(k => nonnegative(batch[k])))
    assert.ok(batch.p50Ms <= batch.p95Ms && batch.p95Ms <= batch.p99Ms)
    let total = 0
    for (const [source, n] of Object.entries(batch.sources)) {
      assert.ok(sources.has(source) && count(n))
      total += n
      result.sources[source] = (result.sources[source] ?? 0) + n
    }
    assert.equal(total, batch.count)
    assert.equal(batch.sources.error ?? 0, batch.errors)
  }
  for (const k of counters) result[k] = stats.reduce((sum, b) => sum + b[k], 0)
  for (const k of rates) result[k] = percentile(stats.map(b => b[k]).sort((a, b) => a - b), 0.5)
  return result
}
