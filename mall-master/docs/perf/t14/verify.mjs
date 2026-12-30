import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { chart, cases } from './render.mjs'
import { catalog, digest, productIds, prompts, schedule, validateBatch } from './experiment.mjs'
import { scoreQuality, validateQueries } from './quality.mjs'
import { medianRounds, summarizeBatch } from './latency.mjs'

const readJson = path => JSON.parse(readFileSync(path, 'utf8'))
const queries = validateQueries(readJson(new URL('queries.json', import.meta.url)), productIds)

function report(run) {
  const { mode, environment, batches } = run
  assert.equal(run.format, 1)
  assert.ok(['quality', 'standard', 'load'].includes(mode))
  assert.ok(Date.parse(run.completed) >= Date.parse(run.started), 'Incomplete experiment')
  assert.equal(environment.catalogHash, digest(catalog))
  assert.equal(environment.products, productIds.length)
  assert.equal(environment.encoder, 'bge-m3')
  assert.equal(environment.dimension, 1024)
  assert.equal(environment.es, '7.17.3')
  assert.match(environment.vectorHash, /^[0-9a-f]{64}$/)
  assert.equal(run.inputs, digest(mode === 'load' ? prompts : queries), 'Input set changed')
  const jobs = schedule(mode, queries)
  assert.equal(batches.length, jobs.length)
  const result = { mode, started: run.started, environment }
  const rounds = {}
  const reference = new Map()
  for (const [i, batch] of batches.entries()) {
    validateBatch(batch, jobs[i])
    const { route, clients, rows, round } = batch
    const stats = summarizeBatch(batch)
    if (mode !== 'load') {
      result[route] = { ...scoreQuality(queries, rows), errors: stats.errors,
        sources: stats.sources, esQueries: batch.esQueries, qdrantQueries: batch.qdrantQueries }
      continue
    }
    const key = route + '-' + clients
    const group = rounds[key] ??= []
    if (round === 0) {
      result[key] = { warmup: stats, drift: 0, rounds: group }
      for (const row of rows) reference.set(key + row.id, JSON.stringify([row.source, row.ids]))
    } else {
      for (const row of rows) {
        if (reference.get(key + row.id) !== JSON.stringify([row.source, row.ids])) result[key].drift++
      }
      group.push(stats)
    }
  }
  for (const [key, stats] of Object.entries(rounds)) result[key].median = medianRounds(stats)
  return result
}

const paths = process.argv.slice(2)
const write = paths.length === 1 && paths[0] === '--render'
const archived = write || paths.length === 0
const names = ['quality', 'standard', 'load']
const runs = (archived ? names.map(name =>
  new URL('../raw/t14/' + name + '.json', import.meta.url)) : paths).map(readJson)
const reports = runs.map(report)
for (const item of reports) assert.deepEqual(item.environment, reports[0].environment)
if (archived) {
  assert.deepEqual(runs.map(r => r.mode), names)
  const files = {
    'results.svg': chart({ ...reports[0], standard: reports[1].standard }),
    'cases.md': cases(queries, [...runs[0].batches, ...runs[1].batches]),
  }
  for (const [name, contents] of Object.entries(files)) {
    const target = new URL(name, import.meta.url)
    if (write) writeFileSync(target, contents)
    else assert.equal(readFileSync(target, 'utf8').replaceAll('\r\n', '\n'), contents, 'Stale ' + name)
  }
}
console.log(JSON.stringify(reports, null, 2))
