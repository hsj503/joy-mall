import assert from 'node:assert/strict'
import test from 'node:test'
import { summarize } from './metrics.mjs'

const ok = {
  status: 200,
  code: 200,
  source: 'both',
  degraded: false,
  ids: [9],
  ms: 10,
  esCount: 1,
  vectorCount: 1,
}
const batch = {
  scene: 'hybrid',
  n: 2,
  elapsed: 500,
  queries: 2,
  vectors: 2,
  rows: [ok, { ...ok, ms: 30 }],
}

test('latency includes errors, throughput counts only valid outcomes', () => {
  const m = summarize({ ...batch, rows: [ok, { ...ok, ms: 30, code: 10003 }] })
  assert.equal(m.p95, 29)
  assert.equal(m.p99, 29.8)
  assert.equal(m.qps, 2)
  assert.equal(m.errors, 1)
})

test('DB fallback and single-channel responses cannot count as verified dual recall', () => {
  assert.equal(summarize(batch).errors, 0)
  assert.throws(() => summarize({ ...batch, queries: 0 }))
  assert.throws(() => summarize({ ...batch, vectors: 0 }))
  for (const change of [{ ids: [] }, { source: 'es' }, { vectorCount: 0 }, { degraded: true }]) {
    assert.equal(summarize({ ...batch, rows: [ok, { ...ok, ...change }] }).errors, 1)
  }
})

test('provider degradation needs traceable gateway fallback with recommendations', () => {
  const row = {
    ...ok,
    source: 'keyword_search',
    provider: 'local',
    gateway: 'keyword_search',
    search: 'both',
    degraded: true,
    sessionOk: true,
    answer: true,
    ms: 8080,
  }
  const fault = { ...batch, scene: 'timeout', elapsed: 8100, calls: 2, rows: [row, row] }
  assert.equal(summarize(fault).fallbacks, 2)
  for (const change of [{ ms: 20 }, { gateway: 'provider' }, { ids: [] }, { answer: false }]) {
    assert.equal(summarize({ ...fault, rows: [row, { ...row, ...change }] }).fallbacks, 1)
  }
})
