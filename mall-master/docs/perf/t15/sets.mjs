import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { catalog, digest, productIds, validateBatch } from '../t14/experiment.mjs'
import { scoreQuality, validateQueries } from '../t14/quality.mjs'

export const readJson = file => JSON.parse(readFileSync(file, 'utf8'))

export function loadSets() {
  const regression = readJson(new URL('../t14/queries.json', import.meta.url))
  const holdout = readJson(new URL('holdout.json', import.meta.url))
  // Validate together so an ID or trimmed query cannot repeat across sets.
  validateQueries([...regression, ...holdout], productIds)
  assert.equal(regression.length, 60)
  assert.ok(holdout.some(q => q.group === 'negative') && holdout.some(q => q.group !== 'negative'))
  return { regression, holdout }
}

export function validateArchive(run, phase, sets) {
  assert.equal(run.format, 't15-v1')
  assert.equal(run.phase, phase)
  assert.ok(Date.parse(run.completed) >= Date.parse(run.started), 'Incomplete run')
  const env = run.environment
  assert.equal(env.es, '7.17.3')
  assert.match(env.node, /^v\d+\.\d+\.\d+$/)
  assert.match(env.qdrant, /^\d+\.\d+\.\d+$/)
  assert.equal(env.encoder, 'bge-m3')
  assert.equal(env.dimension, 1024)
  assert.equal(env.products, catalog.length)
  assert.equal(env.catalogHash, digest(catalog))
  assert.match(env.vectorHash, /^[0-9a-f]{64}$/)
  assert.deepEqual(Object.keys(run.batches), Object.keys(sets))
  for (const [name, samples] of Object.entries(sets)) {
    const batch = run.batches[name]
    assert.equal(batch.inputs, digest(samples), 'Label set changed')
    validateBatch(batch, { route: 'hybrid', clients: 1, round: 1, samples })
  }
}

function hits(query, row) {
  if (row.source === 'error' || row.source === 'keyword_search') return 0
  return row.ids.filter(id => query.relevant.includes(id)).length
}

function summarize(queries, { rows, esQueries, qdrantQueries }) {
  let displayed = 0, relevant = 0, negativeDisplayed = 0
  const sources = {}
  for (const [i, row] of rows.entries()) {
    displayed += row.ids.length
    relevant += hits(queries[i], row)
    if (queries[i].group === 'negative') negativeDisplayed += row.ids.length
    sources[row.source] = (sources[row.source] ?? 0) + 1
  }
  // Micro precision includes every displayed result on both positive and negative queries.
  return {
    ...scoreQuality(queries, rows),
    precision: { relevant, displayed, negativeDisplayed, micro: displayed ? relevant / displayed : null },
    errors: sources.error ?? 0, sources, esQueries, qdrantQueries,
  }
}

export function compare(before, after, sets) {
  validateArchive(before, 'before', sets)
  validateArchive(after, 'after', sets)
  assert.deepEqual(before.environment, after.environment, 'Catalog, vectors or environment changed')
  assert.ok(Date.parse(after.started) >= Date.parse(before.completed), 'Incorrect run order')
  const report = { environment: before.environment }
  for (const [name, queries] of Object.entries(sets)) {
    const a = before.batches[name], b = after.batches[name]
    const recallChanges = { wins: 0, ties: 0, losses: 0 }
    for (const [i, q] of queries.entries()) {
      if (q.group === 'negative') continue
      // Same denominator per question, so compare integer counts directly.
      const diff = hits(q, b.rows[i]) - hits(q, a.rows[i])
      recallChanges[diff > 0 ? 'wins' : diff < 0 ? 'losses' : 'ties']++
    }
    report[name] = { before: summarize(queries, a), after: summarize(queries, b), recallChanges }
  }
  return report
}
