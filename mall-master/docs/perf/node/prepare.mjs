import { randomBytes, randomInt } from 'node:crypto'
import fs from 'node:fs'
import path from 'node:path'
import { dir, read, api, sql, adminLogin, drain } from './local.mjs'

const count = Number(process.argv[3])
if (!Number.isInteger(count) || count < 0 || count > 1000)
  throw Error('Expected 0..1000 test members')
if (sql('SELECT COUNT(*) FROM pms_sku_stock WHERE id=98') !== '1') throw Error('Check fixture SKU')
await adminLogin()
console.log('Ready', await drain())
if (!count) process.exit(0)
const file = path.join(dir, 'members.json')
const members = fs.existsSync(file) ? read('members.json') : []
const tag = Date.now().toString(36)
const phoneBase = '00' + randomInt(100000, 999999)
let next = members.length
async function worker() {
  while (next < count) {
    const index = next++
    const telephone = phoneBase + String(index).padStart(3, '0')
    const username = 'perf7_' + tag + '_' + index
    const password = randomBytes(20).toString('hex')
    const authCode = await api(8085, '/sso/getAuthCode?telephone=' + telephone)
    await api(
      8085,
      '/sso/register',
      new URLSearchParams({ telephone, username, password, authCode }),
    )
    const login = await api(8085, '/sso/login', new URLSearchParams({ username, password }))
    const token = login.tokenHead + login.token
    const { id } = await api(8085, '/sso/info', undefined, token)
    members.push({ id, token })
    if (members.length % 50 === 0) console.log('Prepared', members.length)
    if (members.length % 10 === 0) fs.writeFileSync(file, JSON.stringify(members))
  }
}
const results = await Promise.allSettled(Array.from({ length: 5 }, worker))
fs.writeFileSync(file, JSON.stringify(members))
for (const r of results) if (r.status === 'rejected') throw r.reason
console.log('Total', members.length)
