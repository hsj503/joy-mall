import assert from 'node:assert/strict'
import test from 'node:test'
import { catalog, digest } from '../t14/experiment.mjs'
import { compare } from './sets.mjs'

// Synthetic fixtures only. Tests never read the real held-out labels or run the network client.
const queries = [
  { id: 'a', group: 'category', relevant: [1, 2], query: 'A', basis: 'A' },
  { id: 'b', group: 'model', relevant: [3], query: 'B', basis: 'B' },
  { id: 'c', group: 'negative', relevant: [], query: 'C', basis: 'C' },
]
const sets = { regression: queries }
const es = (id, ids) => ({ id, ids, ms: 1, source: 'es', esCount: ids.length, vectorCount: 0, degraded: true })
const empty = id => ({ ...es(id, []), source: 'empty_result' })

function run(phase, rows) {
  const date = phase === 'before' ? '2026-12-01' : '2026-12-02'
  return {
    format: 't15-v1', phase, started: date + 'T00:00:00Z', completed: date + 'T00:00:01Z',
    environment: {
      es: '7.17.3', qdrant: '1.21.0', node: 'v24.21.0', encoder: 'bge-m3', dimension: 1024,
      products: catalog.length, catalogHash: digest(catalog), vectorHash: 'a'.repeat(64),
    },
    batches: { regression: { route: 'hybrid', round: 1, clients: 1, inputs: digest(queries), elapsedMs: 5,
      esQueries: 3 + rows.filter(r => r.source === 'keyword_search').length, qdrantQueries: 3, rows } },
  }
}

test('positive recall pairs and micro precision include different populations', () => {
  const before = run('before', [es('a', [1, 4]), es('b', [3]), es('c', [1, 2])])
  const after = run('after', [es('a', [2, 1]), empty('b'), empty('c')])
  const result = compare(before, after, sets).regression
  assert.deepEqual(result.recallChanges, { wins: 1, ties: 0, losses: 1 })
  assert.equal(result.before.overall.recallAt10, 0.75)
  assert.equal(result.after.overall.recallAt10, 0.5)
  assert.deepEqual(result.before.precision, { relevant: 2, displayed: 5, negativeDisplayed: 2, micro: 0.4 })
  assert.equal(result.after.precision.micro, 1)
  assert.equal(result.after.negatives.correct, 1)
})

test('fallback counts displayed products, not hits, errors never earn correct rejection', () => {
  const before = run('before', [{...empty('a'), source: 'keyword_search', ids: [1, 2]}, empty('b'),
    { id: 'c', ids: [], source: 'error', failure: 'invalid', ms: 1 }])
  const after = run('after', queries.map(q => empty(q.id)))
  const result = compare(before, after, sets).regression
  assert.equal(result.before.precision.micro, 0)
  assert.equal(result.before.negatives.correct, 0)
  assert.equal(result.before.errors, 1)
  assert.equal(result.after.precision.micro, null)
  assert.equal(result.recallChanges.ties, 2)
})

test('reject invalid evidence or unmatched archives before scoring', () => {
  const before = run('before', queries.map(q => empty(q.id)))
  const after = run('after', queries.map(q => empty(q.id)))
  for (const change of [
    r => { r.completed = undefined },
    r => { r.environment.vectorHash = 'b'.repeat(64) },
    r => { r.phase = 'before' },
    r => { r.batches.regression.inputs = 'wrong' },
    r => { r.batches.regression.rows.reverse() },
    r => { r.batches.regression.esQueries-- },
    r => { r.batches.regression.qdrantQueries-- },
    r => { r.started = before.started },
  ]) {
    const invalid = structuredClone(after)
    change(invalid)
    assert.throws(() => compare(before, invalid, sets))
  }
})
