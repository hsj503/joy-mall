import test from 'node:test'
import assert from 'node:assert/strict'
import { extractResult, schedule, qdrantCount, validateBatch } from './experiment.mjs'

test('read only successful vector queries, including the placeholder braces in the path', () => {
  const query = 'rest_responses_total{method="POST",endpoint="/collections/{collection_name}/points/query",status="200"} 18'
  const others = [query.replace('200', '500'), query.replace('query', 'scroll'), 'rest_responses_total 21']
  assert.equal(qdrantCount(others.join('\n')), 0)
  assert.equal(qdrantCount([query, ...others].join('\n')), 18)
  assert.throws(() => qdrantCount(query.replace('18', 'NaN')))
  assert.throws(() => qdrantCount(query + '\n' + query))
})

test('accept empty ES page, reject partial pages, unknown IDs and mismatched hybrid responses', () => {
  const page = { pageNum: 0, pageSize: 10, total: 0, list: [] }
  assert.deepEqual(extractResult('es', '耳机', page), { source: 'es', ids: [] })
  assert.throws(() => extractResult('es', '耳机', { ...page, total: 1 }))
  assert.throws(() => extractResult('es', '耳机', { ...page, total: 1, list: [{id: 9000}] }))
  const data = { keyword: '耳机', rrfK: 60, items: [{skuId: 44}], source: 'vector',
    degraded: true, esCount: 0, vectorCount: 1 }
  assert.deepEqual(extractResult('hybrid', '耳机', data).ids, [44])
  assert.throws(() => extractResult('hybrid', '手机', data))
  assert.throws(() => extractResult('hybrid', '耳机', { ...data, source: 'both' }))
  assert.throws(() => extractResult('hybrid', '耳机', { ...data, degraded: false }))
})

test('reject wrong sample order, mock counters and timings inconsistent with concurrency', () => {
  const job = schedule('quality', [{id: 'm01'}])[1]
  const row = { id: 'm01', source: 'both', ids: [37], ms: 9, vectorCount: 1, esCount: 1, degraded: false }
  const batch = { route: 'hybrid', clients: 1, round: 1, rows: [row], esQueries: 1, qdrantQueries: 1, elapsedMs: 10 }
  validateBatch(batch, job)
  for (const change of [{rows: [{...row, id: 'm02'}]}, {qdrantQueries: 0}, {elapsedMs: 8}, {esQueries: 2}]) {
    assert.throws(() => validateBatch({...batch, ...change}, job))
  }
})

test('fixed bounded schedule and balanced load prompts', () => {
  const jobs = schedule('load')
  assert.equal(jobs.length, 16)
  for (const job of jobs) {
    assert.ok([1, 4].includes(job.clients))
    const counts = Object.groupBy(job.samples, q => q.id)
    assert.equal(Object.keys(counts).length, 8)
    assert.ok(Object.values(counts).every(list => list.length === (job.round ? 8 : 1)))
  }
})
