import assert from 'node:assert/strict'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { catalog, digest, extractResult, productIds, prompts, qdrantCount, schedule, validateBatch } from './experiment.mjs'
import { validateQueries } from './quality.mjs'

const [mode, ...extra] = process.argv.slice(2)
if (extra.length || !['quality', 'standard', 'load'].includes(mode)) {
  console.error('Usage: node run.mjs quality | standard | load')
  process.exit(2)
}
const queries = mode !== 'load'
  ? validateQueries(JSON.parse(readFileSync(new URL('queries.json', import.meta.url))), productIds)
  : prompts
const esPort = Number(process.env.T14_ES_PORT || 19200)
assert.ok(Number.isInteger(esPort) && esPort > 0 && esPort <= 65535)
const collection = 'collections/joymall_products_bge_m3_v1'
const owner = 'joymall/bge-m3/v1'
const output = fileURLToPath(new URL('../../../../logs/t14/', import.meta.url))
mkdirSync(output, { recursive: true })
const file = join(output, mode + '-' + Date.now() + '.json')

function local(port, path, body) {
  return fetch(`http://127.0.0.1:${port}/${path}`, {
    redirect: 'error', signal: AbortSignal.timeout(10000),
    ...(body ? { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) } : {}),
  })
}

async function read(port, path, body) {
  const res = await local(port, path, body)
  assert.equal(res.status, 200, `Preflight failed on port ${port}`)
  return res.json()
}

async function snapshot() {
  const encoder = await read(18084, 'health')
  assert.equal(encoder.model, 'bge-m3')
  assert.equal(encoder.dimension, 1024)
  const es = (await read(esPort, '')).version.number
  assert.equal(es, '7.17.3')
  const docs = (await read(esPort, 'pms/_search?size=50&_source=id,price')).hits
  assert.equal(docs.total.value, productIds.length)
  assert.deepEqual(docs.hits.map(({ _source: s }) => [s.id, s.price]).sort(([a], [b]) => a - b), catalog)
  const qdrant = (await read(6333, '')).version
  const info = (await read(6333, collection)).result
  assert.equal(info.status, 'green')
  assert.equal(info.config.metadata.owner, owner)
  assert.equal(info.config.params.vectors.size, 1024)
  assert.equal(info.config.params.vectors.distance, 'Cosine')
  const page = (await read(6333, collection + '/points/scroll', {
    limit: 50, with_vector: false, with_payload: ['owner','hash'],
  })).result
  assert.equal(page.next_page_offset, null)
  assert.deepEqual(page.points.map(p => p.id), productIds)
  assert.ok(page.points.every(p => p.payload.owner === owner && /^[a-f0-9]{64}$/i.test(p.payload.hash)))
  return {
    es, qdrant, node: process.version, encoder: encoder.model, dimension: encoder.dimension,
    products: productIds.length, catalogHash: digest(catalog),
    vectorHash: digest(page.points.map(p => [p.id, p.payload.hash])),
  }
}

async function counters() {
  const es = (await read(esPort, 'pms/_stats/search'))._all.primaries.search.query_total
  const metrics = await local(6333, 'metrics')
  assert.equal(metrics.status, 200)
  assert.ok(Number.isSafeInteger(es) && es >= 0)
  return { es, qdrant: qdrantCount(await metrics.text()) }
}

async function queryOnce(route, { id, query }) {
  const start = performance.now()
  let result
  let failure = 'network'
  try {
    const keyword = encodeURIComponent(query)
    const esPath = route === 'standard' ? 'esProduct/search' : 'esProduct/search/simple'
    const response = route === 'hybrid'
      ? await local(8083, `search/hybrid?keyword=${keyword}&topN=10&rrfK=60`)
      : await local(8081, `${esPath}?keyword=${keyword}&pageNum=0&pageSize=10`)
    failure = 'http'
    const body = await response.text()
    assert.equal(response.status, 200)
    failure = 'invalid'
    const envelope = JSON.parse(body)
    failure = 'business'
    assert.equal(envelope.code, 200)
    failure = 'invalid'
    result = extractResult(route, query, envelope.data)
  } catch (e) {
    result = { source: 'error', ids: [], failure: e.name === 'TimeoutError' ? 'timeout' : failure }
  }
  return { id, ...result, ms: Math.round((performance.now() - start) * 1000) / 1000 }
}

async function execute({ route, round, clients, samples }) {
  const before = await counters()
  const rows = new Array(samples.length)
  let next = 0
  const start = performance.now()
  await Promise.all(Array.from({ length: clients }, async () => {
    while (next < samples.length) {
      const i = next++
      rows[i] = await queryOnce(route, samples[i])
    }
  }))
  const elapsedMs = Math.round((performance.now() - start) * 1000) / 1000
  const after = await counters()
  return { route, clients, round, elapsedMs, esQueries: after.es - before.es,
    qdrantQueries: after.qdrant - before.qdrant, rows }
}

const run = {
  format: 1, mode, started: new Date().toISOString(), inputs: digest(queries),
  environment: await snapshot(), batches: [],
}
console.log(file)
try {
  for (const job of schedule(mode, queries)) {
    const batch = await execute(job)
    run.batches.push(batch)
    const errors = batch.rows.filter(r => r.source === 'error').length
    console.log(job.route, job.clients, job.round, batch.elapsedMs, batch.esQueries, batch.qdrantQueries, errors)
    validateBatch(batch, job)
    if (errors && mode === 'load') throw Error('Stopped load after a failed batch')
  }
  assert.deepEqual(await snapshot(), run.environment)
  run.completed = new Date().toISOString()
} finally {
  // Also keep incomplete batches locally for diagnosis. The verifier rejects them.
  writeFileSync(file, JSON.stringify(run) + '\n', { flag: 'wx' })
}
