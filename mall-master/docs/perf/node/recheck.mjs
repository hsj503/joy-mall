// Read-only late check after interruption. Never replace the original observation.
import fs from 'node:fs'
import assert from 'node:assert/strict'
import { drain, sql, stock } from './local.mjs'

const file = process.argv[3]
const { id, final } = JSON.parse(fs.readFileSync(file))
assert.ok(Number.isSafeInteger(id) && id > 0 && final?.rows.length)
const after = await drain()
const rows = sql(
  'SELECT member_id,status FROM seckill_order WHERE activity_id=' + id + ' ORDER BY member_id',
)
  .split(/\r?\n/)
  .map((line) => line.split('\t').map(Number))
assert.deepEqual(rows, final.rows)
const snapshot = { id, checkedAt: new Date().toISOString(), after, redis: stock(id), rows }
fs.writeFileSync(file + '.recheck', JSON.stringify(snapshot) + '\n', { flag: 'wx' })
console.log('Verified unchanged rows:', rows.length, 'Redis:', snapshot.redis)
