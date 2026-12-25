import fs from 'node:fs'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

export const dir = path.resolve(process.argv[2])
if (dir.toLowerCase().startsWith(path.resolve('.').toLowerCase()))
  throw Error('Keep fixtures outside repo')
export const read = (name) => JSON.parse(fs.readFileSync(path.join(dir, name)))
const cfg = read('local.json')
export const sql = (query) =>
  execFileSync(cfg.mysql, ['--no-defaults', '-h127.0.0.1', '-uroot', '-BN', 'mall', '-e', query], {
    encoding: 'utf8',
    env: { ...process.env, MYSQL_PWD: cfg.dbPassword },
  }).trim()
export const stock = (id) =>
  execFileSync(cfg.redis, ['--raw', 'GET', 'mall:seckill:stock:' + id], { encoding: 'utf8' })
    .trim()
    .replaceAll('"', '')
export async function queues() {
  const auth = Buffer.from(cfg.mqUser + ':' + cfg.mqPassword).toString('base64')
  const res = await fetch('http://127.0.0.1:15672/api/queues/%2F', {
    headers: { Authorization: 'Basic ' + auth },
    signal: AbortSignal.timeout(5000),
  })
  if (!res.ok) throw Error('MQ HTTP ' + res.status)
  const data = await res.json()
  return ['mall.seckill.order.queue', 'mall.order.delay.queue', 'mall.order.close.queue'].map(
    (name) => {
      const q = data.find((x) => x.name === name)
      if (
        !q ||
        q.messages == null ||
        (name.includes('delay') && q.arguments['x-message-ttl'] !== 10000)
      )
        throw Error('Check RabbitMQ queue and TTL: ' + name)
      return {
        name,
        ready: q.messages_ready,
        unacked: q.messages_unacknowledged,
        consumers: q.consumers,
      }
    },
  )
}
export async function api(port, route, body, token) {
  const form = body instanceof URLSearchParams
  const headers = {
    'Content-Type': form ? 'application/x-www-form-urlencoded' : 'application/json',
  }
  if (token) headers.Authorization = token
  const res = await fetch('http://127.0.0.1:' + port + route, {
    method: body ? 'POST' : 'GET',
    headers,
    body: form ? body : JSON.stringify(body),
    signal: AbortSignal.timeout(12000),
    redirect: 'error',
  })
  if (!res.ok) throw Error(route.split('?')[0] + ' HTTP ' + res.status)
  const reply = await res.json()
  if (reply.code !== 200) throw Error(route.split('?')[0] + ' code ' + reply.code)
  return reply.data
}
export async function adminLogin() {
  const { tokenHead, token } = await api(8080, '/admin/login', {
    username: 'admin',
    password: cfg.adminPassword,
  })
  return tokenHead + token
}
export async function drain() {
  for (let i = 0; i < 15; i++) {
    const qs = await queues()
    if (qs.every((q) => q.ready === 0 && q.unacked === 0) && qs[0].consumers && qs[2].consumers)
      return qs
    await sleep(1000)
  }
  throw Error('Check MQ backlog / consumers')
}
