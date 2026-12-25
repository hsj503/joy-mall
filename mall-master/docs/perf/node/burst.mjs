import fs from 'node:fs'
import path from 'node:path'
import net from 'node:net'
import http from 'node:http'
import { once } from 'node:events'
import { setTimeout as wait } from 'node:timers/promises'
import { api, adminLogin, drain, sql, stock, read } from './local.mjs'

// Usage: node burst.mjs PRIVATE_DIR NEW_OUTPUT_DIR 10,50,100
const out = path.resolve(process.argv[3])
const sizes = process.argv[4].split(',').map(Number)
const pool = read('members.json')
if (
  !sizes.length ||
  sizes.length > 8 ||
  sizes.some((n) => !Number.isInteger(n) || n < 2 || n > 1000 || n > pool.length)
)
  throw Error('Expected 1..8 batches, each with 2..1000 distinct prepared members')
if (new Set(pool.map((m) => m.id)).size !== pool.length) throw Error('Duplicate fixture members')
fs.mkdirSync(out)
const admin = await adminLogin()
const host = '127.0.0.1',
  port = 8085
const ms = () => performance.now()
const rounded = (n) => Number(n.toFixed(3))
const stamp = (delta) => new Date(Date.now() + delta + 8 * 3600000).toISOString().slice(0, 19)
const route = '/admin/seckill/activity'
function pct(times, p) {
  const t = [...times].sort((a, b) => a - b)
  const k = (t.length - 1) * p,
    i = Math.floor(k)
  return t.length ? rounded(t[i] + (k - i) * (t[Math.ceil(k)] - t[i])) : null
}
async function burst(members, id) {
  // Open all TCP connections first. Release writes synchronously in one event loop turn.
  const sockets = members.map(() => net.createConnection({ host, port }).setNoDelay(true))
  try {
    await Promise.all(sockets.map((s) => once(s, 'connect', { signal: AbortSignal.timeout(6000) })))
    // Align this batch with the local JVM flight recording. Latencies use the monotonic clock.
    const startedAtMs = Date.now()
    const start = ms()
    const records = await Promise.all(
      members.map(
        ({ id: member, token }, i) =>
          new Promise((resolve) => {
            const begin = ms()
            function done(status, code) {
              resolve({
                member,
                startMs: rounded(begin - start),
                endMs: rounded(ms() - start),
                status,
                code,
              })
            }
            const req = http.request(
              {
                host,
                port,
                path: '/portal/seckill/order?activityId=' + id,
                method: 'POST',
                createConnection: () => sockets[i],
                headers: {
                  Authorization: token,
                  'X-Member-Id': member,
                  Connection: 'close',
                  'Content-Length': 0,
                },
              },
              (res) => {
                let body = ''
                res.setEncoding('utf8').on('data', (chunk) => (body += chunk))
                res.on('error', () => done(res.statusCode, -1))
                res.on('end', () => {
                  try {
                    done(res.statusCode, JSON.parse(body).code ?? -1)
                  } catch {
                    done(res.statusCode, -1)
                  }
                })
              },
            )
            req
              .on('error', () => done(0, -1))
              .setTimeout(8000, () => req.destroy())
              .end()
          }),
      ),
    )
    const rt = records.map((x) => x.endMs - x.startMs)
    const ok = records.filter((x) => x.status === 200 && x.code === 200)
    const elapsedMs = Math.max(...records.map((x) => x.endMs))
    const summary = {
      elapsedMs,
      dispatchMs: records.at(-1).startMs,
      firstResponseMs: Math.min(...records.map((x) => x.endMs)),
      accepted: ok.length,
      soldOut: records.filter((x) => x.code === 20001).length,
      duplicate: records.filter((x) => x.code === 20002).length,
      errors: records.filter((x) => x.status !== 200 || ![200, 20001, 20002].includes(x.code))
        .length,
      acceptedQps: rounded((1000 * ok.length) / elapsedMs),
      p95: pct(rt, 0.95),
      p99: pct(rt, 0.99),
      acceptedP99: pct(
        ok.map((x) => x.endMs - x.startMs),
        0.99,
      ),
    }
    console.log(summary)
    return { startedAtMs, summary, records }
  } finally {
    sockets.forEach((s) => s.destroy())
  }
}
for (const [index, n] of sizes.entries()) {
  const before = await drain()
  const members = pool.slice(0, n)
  const quantity = Math.floor((n * 2) / 3)
  const id = await api(
    8080,
    route,
    {
      skuId: 98,
      seckillPrice: 9.99,
      stock: quantity,
      startTime: stamp(-60000),
      endTime: stamp(120000),
    },
    admin,
  )
  if (!Number.isSafeInteger(id) || id <= 0) throw Error('Invalid activity ID')
  const file = path.join(out, String(index + 1) + '-c' + n + '.json')
  const data = { n, id, quantity, before, createdAt: new Date().toISOString() }
  const save = () => fs.writeFileSync(file, JSON.stringify(data) + '\n')
  save()
  console.log('Activity', id, 'clients', n, 'stock', quantity)
  if (!(await api(8080, route + '/' + id + '/online', {}, admin)) || Number(stock(id)) !== quantity)
    throw Error('Preheat failed')
  const start = ms()
  data.unique = await burst(members, id)
  save()
  const query =
    'SELECT member_id,status FROM seckill_order WHERE activity_id=' + id + ' ORDER BY member_id'
  const sample = () => {
    const raw = sql(query)
    const rows = raw ? raw.split(/\r?\n/).map((line) => line.split('\t').map(Number)) : []
    return { atMs: rounded(ms() - start), rows }
  }
  data.initial = sample()
  save()
  if (data.unique.summary.errors === 0) {
    data.repeat = await burst(members, id)
    save()
  }
  const ids = new Set(
    data.unique.records.filter((r) => r.status === 200 && r.code === 200).map((r) => r.member),
  )
  data.timeline = []
  let rows, atMs
  do {
    ;({ rows, atMs } = sample())
    const closed = rows.filter((r) => r[1] === 3).length
    data.timeline.push({ atMs, count: rows.length, closed })
    if (rows.length >= ids.size && closed === rows.length && atMs >= 10500) break
    await wait(300)
  } while (ms() - start < 40000)
  data.final = { rows, atMs, redis: stock(id) }
  save()
  data.after = await drain()
  const found = new Set(rows.map((r) => r[0]))
  const stats = (data.reconcile = {
    missing: [...ids].filter((i) => !found.has(i)),
    unexpected: [...found].filter((i) => !ids.has(i)),
    duplicates: rows.length - found.size,
    over: Math.max(0, rows.length - quantity),
    closed: rows.filter((r) => r[1] === 3).length,
    redis: stock(id),
    observedInsertedMs:
      data.initial.rows.length === quantity
        ? data.initial.atMs
        : (data.timeline.find((t) => t.count === quantity)?.atMs ?? null),
  })
  console.log('Reconciliation', stats)
  save()
  if (
    data.unique.summary.errors ||
    data.repeat?.summary.errors ||
    data.repeat?.summary.accepted !== 0 ||
    data.unique.summary.accepted !== quantity ||
    data.repeat?.summary.duplicate !== quantity ||
    data.unique.summary.soldOut !== n - quantity ||
    data.repeat?.summary.soldOut !== n - quantity ||
    stats.missing.length ||
    stats.unexpected.length ||
    stats.over ||
    stats.duplicates ||
    stats.closed !== quantity ||
    Number(stats.redis) !== quantity
  )
    throw Error('Stopped before next batch. Check evidence: ' + file)
}
