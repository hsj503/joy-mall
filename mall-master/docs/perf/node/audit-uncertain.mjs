import assert from 'node:assert/strict'
import fs from 'node:fs'
import { checkBurst, checkQueues } from './checks.mjs'

// An incident audit is separate from verify.mjs. A timeout is never a successful admission.
const run = JSON.parse(fs.readFileSync(process.argv[2]))
const { id, n, quantity, unique, repeat, final, reconcile, after } = run
assert.equal(repeat, undefined, 'Expected a batch stopped before replay')
assert.equal(quantity, Math.floor((2 * n) / 3))
checkQueues(run.before)
checkQueues(after)
checkBurst(unique, n)
assert.ok(unique.records.every((r) => [200, 20001, 20004].includes(r.code)))
const members = (code) => unique.records.filter((r) => r.code === code).map((r) => r.member)
const ok = members(200)
const uncertain = members(20004)
assert.ok(uncertain.length > 0)
assert.equal(uncertain.length, unique.summary.errors)

const orders = new Set(final.rows.map(([member]) => member))
assert.equal(orders.size, final.rows.length)
assert.equal(final.rows.length, quantity)
assert.ok(final.rows.every(([, status]) => status === 3))
assert.deepEqual(orders, new Set([...ok, ...uncertain]))
assert.deepEqual(new Set(reconcile.unexpected), new Set(uncertain))
assert.deepEqual(reconcile.missing, [])
assert.equal(reconcile.duplicates, 0)
assert.equal(reconcile.over, 0)
assert.equal(reconcile.closed, quantity)
assert.equal(Number(reconcile.redis), quantity)
console.log({
  id,
  performance: 'FAILED',
  p99Ms: unique.summary.p99,
  accepted: ok.length,
  uncertain: uncertain.length,
  soldOut: members(20001).length,
  closed: orders.size,
  restocked: Number(reconcile.redis),
})
