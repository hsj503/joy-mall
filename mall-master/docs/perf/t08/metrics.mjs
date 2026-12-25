import assert from 'node:assert/strict'

const round = (n) => Number(n.toFixed(3))
const fault = new Set(['empty', 'http503', 'timeout'])

function valid(scene, r) {
  if (
    r.status !== 200 ||
    r.code !== 200 ||
    !r.ids?.length ||
    !r.ids.every(Number.isSafeInteger) ||
    new Set(r.ids).size !== r.ids.length
  )
    return false
  if (scene === 'keyword') return r.ids.length <= 10
  if (scene === 'hybrid' || scene === 'mock') {
    return (
      r.ids.length <= 10 &&
      r.source === 'both' &&
      r.degraded === false &&
      r.esCount > 0 &&
      r.vectorCount > 0
    )
  }
  if (!r.answer || !r.sessionOk || r.search !== 'both' || r.ids.length > 3) return false
  if (fault.has(scene)) {
    return (
      r.gateway === 'keyword_search' &&
      r.source === 'keyword_search' &&
      r.provider === 'local' &&
      r.degraded === true &&
      (scene !== 'timeout' || r.ms >= 7800)
    )
  }
  return (
    r.provider === (scene === 'stub' ? 'dify' : 'mock') &&
    r.gateway === 'provider' &&
    r.source === 'both' &&
    r.degraded === false
  )
}

export function summarize({ scene, n, rows, elapsed, queries, calls, vectors }) {
  assert.ok(['keyword', 'hybrid', 'mock', 'history', 'new', 'stub', ...fault].includes(scene))
  assert.ok(rows.length === n && n > 0 && elapsed > 0)
  const remote = ['hybrid', 'stub', 'http503', 'timeout'].includes(scene)
  assert.equal(queries, remote || scene === 'keyword' ? n : 0, 'ES query count')
  assert.equal(vectors, remote ? n : 0, 'fixture vector calls')
  assert.equal(calls ?? 0, remote && scene !== 'hybrid' ? n : 0, 'fixture chat calls')
  const times = rows.map((r) => r.ms).sort((a, b) => a - b)
  assert.ok(times.every((t) => Number.isFinite(t) && t >= 0 && t <= elapsed))
  const percentile = (p) => {
    const k = (n - 1) * p,
      i = Math.floor(k)
    return round(times[i] + (k - i) * (times[Math.ceil(k)] - times[i]))
  }
  const success = rows.filter((r) => valid(scene, r)).length
  return {
    qps: round((success * 1000) / elapsed),
    p95: percentile(0.95),
    p99: percentile(0.99),
    errors: n - success,
    fallbacks: fault.has(scene) ? success : 0,
  }
}
