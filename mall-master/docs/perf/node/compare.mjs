import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const dirs = process.argv.slice(2)
assert.equal(dirs.length, 2, 'Usage: node compare.mjs before-dir after-dir')
// Reconcile all requests and orders, including warm-up and replay, before aggregating.
const check = fileURLToPath(new URL('./verify.mjs', import.meta.url))
execFileSync(process.execPath, [check, ...dirs], { stdio: 'inherit' })

const median = (values) => {
  const sorted = [...values].sort((a, b) => a - b)
  const i = Math.floor(sorted.length / 2)
  return (sorted[i] + sorted[sorted.length - 1 - i]) / 2
}
const readGroup = (dir) => {
  const runs = fs
    .readdirSync(dir)
    .filter((name) => name.endsWith('.json'))
    .sort()
    .map((name) => JSON.parse(fs.readFileSync(path.join(dir, name))))
  const windows = runs.filter((run) => run.n === 1000)
  assert.ok(windows.length, 'Expected at least one 1000-client batch')
  const events = fs
    .readFileSync(path.join(dir, 'waits.tsv'), 'utf8')
    .trim()
    .split(/\r?\n/)
    .slice(1)
    .map((line) => {
      const [id, segment, type, count, ms] = line.split('\t')
      return { id: +id, segment, type, count: +count, ms: +ms }
    })
  assert.deepEqual(new Set(events.map((e) => e.id)), new Set(windows.map((w) => w.id)))
  const parks = (segment) =>
    events
      .filter((e) => e.segment === segment && e.type === 'jdk.ThreadPark')
      .reduce((total, e) => total + e.count, 0)
  const metric = (name) => median(windows.map((w) => w.unique.summary[name]))
  return {
    runs,
    stats: {
      dir,
      rounds: windows.length,
      acceptedQps: metric('acceptedQps'),
      p95Ms: metric('p95'),
      p99Ms: metric('p99'),
      worstP99Ms: Math.max(...windows.map((w) => w.unique.summary.p99)),
      subSecond: windows.filter((w) => w.unique.summary.p99 < 1000).length,
      observedInsertedMs: median(windows.map((w) => w.reconcile.observedInsertedMs)),
      authLogParks: parks('log_auth'),
      publishParks: parks('publish'),
    },
  }
}
const [before, after] = dirs.map(readGroup)
assert.equal(before.runs.length, after.runs.length)
for (const [index, a] of before.runs.entries()) {
  const b = after.runs[index]
  assert.equal(a.n, b.n)
  assert.equal(a.quantity, b.quantity)
  assert.deepEqual(a.before, b.before)
  assert.deepEqual(
    a.unique.records.map((x) => x.member),
    b.unique.records.map((x) => x.member),
    'Different member pool or dispatch order',
  )
}
console.table([before.stats, after.stats])
