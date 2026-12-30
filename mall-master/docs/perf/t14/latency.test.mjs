import assert from 'node:assert/strict'
import test from 'node:test'
import { medianRounds, summarizeBatch } from './latency.mjs'

const es = { id: 'p1', ids: [37], source: 'es', ms: 10 }
const failure = { id: 'p2', ids: [], source: 'error', ms: 130 }

test('错误计入时延，降级和空结果仍计入有效吞吐', () => {
  const rows = [
    failure,
    { ...es, source: 'vector', vectorCount: 2, degraded: true, ms: 30 },
    { ...es, source: 'both', vectorCount: 1, degraded: false, ms: 20 },
    { ...es, ids: [], source: 'empty_result', vectorCount: 0, degraded: true },
  ]
  const stats = summarizeBatch({ rows, elapsedMs: 900 })
  assert.equal(stats.count, 4)
  assert.equal(stats.errors, 1)
  assert.equal(stats.validQps, 3000 / 900)
  assert.equal(stats.p50Ms, 25)
  assert.ok(Math.abs(stats.p95Ms - 115) < 1e-10)
  assert.ok(Math.abs(stats.p99Ms - 127) < 1e-10)
  assert.deepEqual(stats.sources, { vector: 1, both: 1, error: 1, empty_result: 1 })
  assert.equal(stats.degraded, 2)
  assert.equal(stats.vectorHits, 2)
  assert.equal(rows[0], failure)
})

test('单条错误的有效吞吐为零，所有分位数相同', () => {
  assert.deepEqual(summarizeBatch({ rows: [failure], elapsedMs: 130 }), {
    count: 1, errors: 1, validQps: 0, p50Ms: 130, p95Ms: 130, p99Ms: 130,
    sources: { error: 1 }, vectorHits: 0, degraded: 0,
  })
})

test('多轮各自取中位数，计数求和，保留所有来源', () => {
  const a = summarizeBatch({ rows: [failure], elapsedMs: 200 })
  const b = summarizeBatch({ rows: [es, es], elapsedMs: 20 })
  const c = summarizeBatch({ rows: [
    { ...es, ms: 5, source: 'vector', vectorCount: 1, degraded: true },
  ], elapsedMs: 40 })
  assert.deepEqual(medianRounds([a, c, b]), {
    count: 4, errors: 1, validQps: 25, p50Ms: 10, p95Ms: 10, p99Ms: 10,
    sources: { error: 1, es: 2, vector: 1 }, vectorHits: 1, degraded: 1,
  })
  assert.equal(medianRounds([a, b]).p95Ms, 70)
  assert.deepEqual(medianRounds([b]), b)
})

test('拒绝无样本、异常时长或来源、无效计数和矛盾汇总', () => {
  const batch = { rows: [es], elapsedMs: 20 }
  assert.throws(() => summarizeBatch({ ...batch, rows: [] }))
  for (const elapsedMs of [0, -1, Infinity, NaN, 9]) {
    assert.throws(() => summarizeBatch({ ...batch, elapsedMs }))
  }
  for (const change of [{ ms: -1 }, { ms: NaN }, { source: 'constructor' },
    { vectorCount: -1 }, { degraded: 1 }, { esCount: 0.5 }]) {
    assert.throws(() => summarizeBatch({ ...batch, rows: [{ ...es, ...change }] }))
  }
  const stats = summarizeBatch(batch)
  assert.throws(() => medianRounds([]))
  for (const change of [{ count: 2 }, { errors: 1 }, { p95Ms: 5 }, { validQps: Infinity }]) {
    assert.throws(() => medianRounds([{ ...stats, ...change }]))
  }
})
