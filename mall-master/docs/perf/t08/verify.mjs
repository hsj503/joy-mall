import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { summarize } from './metrics.mjs'

const raw = fileURLToPath(new URL('../raw/', import.meta.url))
const summaries = []
const baseline = new Map()
const counts = {
  requests: 0,
  sessions: 128,
  turns: 1,
  mockOk: 1,
  mockFallback: 0,
  fixtureOk: 0,
  fixtureFallback: 0,
  slowFallback: 0,
}
const mock = { mock: 256, history: 64, new: 64 }
const plan = {
  before: mock,
  after: { ...mock, empty: 32 },
  integrated: { keyword: 256, hybrid: 256, stub: 32, http503: 32, timeout: 8 },
}
for (const [phase, scenes] of Object.entries(plan)) {
  const dir = path.join(raw, 't08-' + phase)
  const batches = fs
    .readdirSync(dir)
    .filter((file) => file.endsWith('.json'))
    .map((file) => JSON.parse(fs.readFileSync(path.join(dir, file), 'utf8')))
  assert.ok(batches.every((b) => b.phase === phase && Object.hasOwn(scenes, b.scene)))
  for (const [scene, n] of Object.entries(scenes)) {
    const rounds = batches.filter((b) => b.scene === scene).sort((a, b) => a.round - b.round)
    const repeated = n >= 64
    assert.deepEqual(
      rounds.map((r) => r.round),
      repeated ? [0, 1, 2, 3] : [1],
    )
    const measured = []
    for (const b of rounds) {
      assert.equal(b.n, b.round === 0 && n === 256 ? 32 : n)
      assert.equal(b.clients, b.round === 0 ? 4 : repeated ? 16 : 8)
      const result = summarize(b)
      assert.equal(result.errors, 0, phase + '/' + scene + ' unexpected response')
      counts.requests += b.n
      if (scene === 'hybrid') {
        for (const [i, row] of b.rows.entries()) {
          assert.equal(row.esCount, [5, 6, 2, 1][i % 4])
          assert.equal(row.vectorCount, Math.min(3, row.esCount))
        }
      }
      if (!['mock', 'keyword', 'hybrid'].includes(scene)) {
        counts.turns += b.n
        if (scene !== 'history') counts.sessions += b.n
        const prefix = phase === 'integrated' ? 'fixture' : 'mock'
        counts[prefix + 'Ok'] += b.n - result.fallbacks
        counts[prefix + 'Fallback'] += result.fallbacks
        if (scene === 'timeout') counts.slowFallback += result.fallbacks
      }
      if (b.round) measured.push(result)
      const key = scene + '-' + b.round
      const ids = b.rows.map((r) => r.ids)
      if (phase === 'before') baseline.set(key, ids)
      if (phase === 'after' && scene !== 'empty')
        assert.deepEqual(ids, baseline.get(key), key + ' ranking changed')
    }
    const median = (k) =>
      measured.map((r) => r[k]).sort((a, b) => a - b)[Math.floor(measured.length / 2)]
    summaries.push({
      phase,
      scene,
      samples: n * measured.length,
      qps: median('qps'),
      p95: median('p95'),
      p99: median('p99'),
      errors: 0,
      fallbacks: measured.reduce((sum, r) => sum + r.fallbacks, 0),
      roundsP95: measured.map((r) => r.p95).join('/'),
    })
  }
}
// Each bank starts with 64 sessions, 256 pairs per session. One manual follow-up
// in session 65 is verified separately and included in the initial counts above.
const { requests, turns, ...totals } = counts
const messages = 128 * 256 + turns
const audit = JSON.parse(fs.readFileSync(path.join(raw, 't08-audit.json'), 'utf8'))
assert.deepEqual(audit, {
  ...totals,
  users: messages,
  assistants: messages,
  wrongSize: 0,
  calls: turns,
})
console.table(summaries)
console.log({ requests, turns, ...totals })
