import fs from 'node:fs'
import path from 'node:path'
import assert from 'node:assert/strict'
import { checkBurst, checkQueues } from './checks.mjs'

const dirs = process.argv.slice(2)
assert.ok(dirs.length, 'Specify one or more result directories or JSON files')
const activities = new Set()
let emptySamples = 0
let total = 0,
  requests = 0
for (const input of dirs) {
  const singleFile = fs.statSync(input).isFile()
  const dir = singleFile ? path.dirname(input) : input
  const files = singleFile
    ? [path.basename(input)]
    : fs
        .readdirSync(dir)
        .filter((name) => name.endsWith('.json'))
        .sort()
  assert.ok(files.length)
  for (const file of files) {
    const d = JSON.parse(fs.readFileSync(path.join(dir, file)))
    const { id, n, quantity, unique, repeat, final } = d
    assert.ok(final && unique && repeat, 'Incomplete records: ' + file)
    let late
    if (!d.after) {
      const sidecar = path.join(dir, file + '.recheck')
      assert.ok(fs.existsSync(sidecar), 'Missing queue snapshot. Run recheck.mjs for ' + file)
      late = JSON.parse(fs.readFileSync(sidecar))
      assert.equal(late.id, id)
      assert.deepEqual(late.rows, final.rows)
      console.log('Late queue/stock check for', id, late.checkedAt)
    }
    assert.ok(!activities.has(id))
    activities.add(id)
    assert.ok(Number.isSafeInteger(id) && id > 0 && Number.isInteger(n) && n >= 2)
    assert.equal(quantity, Math.floor((2 * n) / 3))
    checkQueues(d.before)
    checkQueues(d.after ?? late.after)
    for (const batch of [unique, repeat]) {
      checkBurst(batch, n)
      assert.equal(batch.summary.errors, 0)
      requests += n
    }
    const accepted = new Set(unique.records.filter((x) => x.code === 200).map((x) => x.member))
    assert.equal(accepted.size, quantity)
    assert.ok(unique.records.every((x) => x.code !== 20002))
    assert.deepEqual(
      repeat.records.map((x) => x.member),
      unique.records.map((x) => x.member),
    )
    assert.ok(repeat.records.every((x) => x.code === (accepted.has(x.member) ? 20002 : 20001)))
    assert.equal(final.rows.length, quantity)
    assert.ok(final.rows.every(([, status]) => status === 3))
    assert.deepEqual(new Set(final.rows.map(([id]) => id)), accepted)
    assert.equal(Number(d.reconcile?.redis ?? late?.redis), quantity)
    assert.ok(d.initial.rows.every(([member]) => accepted.has(member)))
    let previous = { atMs: d.initial.atMs, count: d.initial.rows.length, closed: 0 }
    for (const [index, point] of d.timeline.entries()) {
      assert.ok(point.atMs > previous.atMs)
      // A transient empty read during closing does not establish a new order count.
      // Only flag an isolated gap bracketed by two full observations. Never infer a value.
      if (
        point.count === 0 &&
        point.closed === 0 &&
        previous.count === quantity &&
        previous.closed > 0 &&
        d.timeline[index + 1]?.count === quantity
      ) {
        emptySamples++
        console.warn('Empty intermediate SQL sample during closing', { id, atMs: point.atMs })
        continue
      }
      assert.ok(point.count >= previous.count && point.count <= quantity)
      assert.ok(point.closed >= previous.closed && point.closed <= point.count)
      previous = point
    }
    assert.deepEqual(previous, { atMs: final.atMs, count: quantity, closed: quantity })
    const inserted =
      d.initial.rows.length === quantity
        ? { atMs: d.initial.atMs, closed: d.initial.rows.filter((r) => r[1] === 3).length }
        : d.timeline.find((t) => t.count === quantity)
    assert.ok(inserted)
    assert.equal(inserted.closed, 0)
    if (!late)
      assert.deepEqual(d.reconcile, {
        missing: [],
        unexpected: [],
        duplicates: 0,
        over: 0,
        closed: quantity,
        redis: String(quantity),
        observedInsertedMs: inserted.atMs,
      })
    total += quantity
    const s = unique.summary
    console.log(
      [
        id,
        n,
        quantity,
        s.acceptedQps,
        s.p95,
        s.p99,
        s.acceptedP99,
        inserted.atMs,
        final.atMs,
        d.before[0].consumers,
      ].join('\t'),
    )
  }
}
console.log({ activities: activities.size, requests, orders: total, emptySamples })
