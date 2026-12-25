import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import http from 'node:http'
import { once } from 'node:events'
import { summarize } from './metrics.mjs'

const [phase, out, first] = process.argv.slice(2)
const firstMember = Number(first)
assert.ok(['before', 'after', 'integrated'].includes(phase) && out)
assert.ok(Number.isSafeInteger(firstMember) && firstMember > 0)
const words = ['手机', '小米', '华为', '三星']
const es = 'http://127.0.0.1:19200'
const ai = 'http://127.0.0.1:18083'
const search = 'http://127.0.0.1:18081'
const integrated = phase === 'integrated'
let scene,
  calls = 0,
  vectors = 0,
  sequence = 0
const elapsed = (start) => +(performance.now() - start).toFixed(3)
async function get(url) {
  const r = await fetch(url, { signal: AbortSignal.timeout(5000), redirect: 'error' })
  assert.equal(r.status, 200)
  return r.json()
}
async function counter() {
  return (await get(es + '/pms/_stats/search'))._all.total.search.query_total
}

// Local-only protocol fixture. No prompt, user, token or response text is persisted.
async function fixture() {
  const dataset = new Map()
  for (const w of words) {
    const list = (
      await get(search + '/esProduct/search/simple?pageSize=10&keyword=' + encodeURIComponent(w))
    ).data.list
    assert.ok(list.length)
    dataset.set(
      w,
      list
        .slice(0, 3)
        .reverse()
        .map(({ id, name }) => ({ id, text: name, score: 1 })),
    )
  }
  const server = http.createServer(async (req, res) => {
    const send = (status, body) => {
      if (!res.destroyed)
        res.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(body))
    }
    try {
      if (req.method !== 'POST') return send(405, {})
      let body = ''
      for await (const chunk of req) {
        body += chunk
        if (body.length > 8192) return send(413, {})
      }
      const { query, dataset_id } = JSON.parse(body)
      if (!dataset.has(query)) return send(400, {})
      if (req.url === '/v1/datasets/search' && dataset_id === 't08-local') {
        vectors++
        return send(200, { data: dataset.get(query) })
      }
      if (req.url !== '/v1/chat-messages') return send(404, {})
      calls++
      if (scene === 'http503') return send(503, {})
      if (scene === 'timeout') {
        const timer = setTimeout(() => send(200, { answer: 'late' }), 9500)
        res.once('close', () => clearTimeout(timer))
        return
      }
      send(200, { answer: 'local T08 fixture' })
    } catch {
      send(400, {})
    }
  })
  server.listen(18086, '127.0.0.1')
  await once(server, 'listening')
  return server
}

async function request(i, bank) {
  const keyword = words[i % words.length]
  const query = '?keyword=' + encodeURIComponent(keyword)
  const sessionId = scene === 'history' ? bank + i + 1 : undefined
  const memberId = firstMember + bank + i
  let url = ai + '/search/hybrid' + query + '&topN=10&rrfK=60'
  const options = { signal: AbortSignal.timeout(14000), redirect: 'error' }
  if (scene === 'keyword') url = search + '/esProduct/search' + query + '&pageSize=10&pageNum=0'
  else if (!['mock', 'hybrid'].includes(scene)) {
    url = ai + '/ai/chat'
    const question = scene === 'empty' ? '手机 __provider_down__' : '手机'
    options.method = 'POST'
    options.headers = { 'Content-Type': 'application/json', 'X-Member-Id': String(memberId) }
    options.body = JSON.stringify({ question, memberId, sessionId, topN: 3 })
  }
  const start = performance.now()
  try {
    const response = await fetch(url, options)
    const { code, data: d } = await response.json()
    const ms = elapsed(start)
    const row = {
      ms,
      status: response.status,
      code,
      ids: (d?.list ?? d?.items ?? []).map((x) => x.skuId ?? x.id),
      source: d?.source,
      degraded: d?.degraded,
      esCount: d?.esCount,
      vectorCount: d?.vectorCount,
    }
    if (options.method)
      Object.assign(row, {
        provider: d?.provider,
        gateway: d?.gatewaySource,
        search: d?.searchSource,
        sessionOk: sessionId ? d?.sessionId === sessionId : d?.sessionId > 128,
        answer: Boolean(d?.answer?.trim()),
      })
    return row
  } catch {
    return { ms: elapsed(start), status: 0, code: null, ids: [] }
  }
}

async function batch(name, round, n, clients, bank = 0) {
  scene = name
  calls = vectors = 0
  const before = await counter()
  const rows = Array(n)
  let next = 0
  const start = performance.now()
  await Promise.all(
    Array.from({ length: clients }, async () => {
      while (next < n) {
        const i = next++
        rows[i] = await request(i, bank)
      }
    }),
  )
  const result = {
    phase,
    scene,
    round,
    n,
    clients,
    elapsed: elapsed(start),
    queries: (await counter()) - before,
    calls,
    vectors,
    rows,
  }
  const file = path.join(out, ++sequence + '-' + scene + '-' + round + '.json')
  fs.writeFileSync(file, JSON.stringify(result) + '\n', { flag: 'wx' })
  const summary = summarize(result)
  console.log(scene, round, summary)
  assert.equal(summary.errors, 0, 'Stopped after unexpected responses: ' + file)
}

assert.equal((await get(es + '/')).cluster_name, 'joymall-t08')
assert.equal((await get(es + '/pms/_count')).count, 20)
fs.mkdirSync(out)
const server = integrated ? await fixture() : null
try {
  if (integrated) {
    for (const s of ['keyword', 'hybrid']) await batch(s, 0, 32, 4)
    for (let r = 1; r <= 3; r++) {
      for (const s of r % 2 ? ['keyword', 'hybrid'] : ['hybrid', 'keyword'])
        await batch(s, r, 256, 16)
    }
    await batch('stub', 1, 32, 8, 384)
    await batch('http503', 1, 32, 8, 416)
    await batch('timeout', 1, 8, 8, 448)
  } else {
    const bank = phase === 'before' ? 0 : 64
    for (let r = 0; r <= 3; r++) {
      await batch('mock', r, r ? 256 : 32, r ? 16 : 4)
      await batch('history', r, 64, r ? 16 : 4, bank)
      await batch('new', r, 64, r ? 16 : 4, bank + 128)
    }
    if (phase === 'after') await batch('empty', 1, 32, 8, 256)
  }
} finally {
  server?.close()
  server?.closeAllConnections()
}
