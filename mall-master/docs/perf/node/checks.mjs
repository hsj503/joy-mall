import assert from 'node:assert/strict'

export function checkQueues(queues) {
  assert.deepEqual(
    queues.map((q) => q.name),
    ['mall.seckill.order.queue', 'mall.order.delay.queue', 'mall.order.close.queue'],
  )
  assert.ok(queues.every((q) => q.ready === 0 && q.unacked === 0))
  assert.ok(queues[0].consumers > 0 && queues[2].consumers > 0)
}

function percentile(rows, p) {
  if (!rows.length) return null
  const times = rows.map((x) => x.endMs - x.startMs).sort((a, b) => a - b)
  const k = p * (times.length - 1)
  const i = Math.floor(k)
  return +(times[i] + (k - i) * (times[Math.ceil(k)] - times[i])).toFixed(3)
}

// Derive the timing and outcome counts from individual responses, including failed batches.
export function checkBurst({ records, summary }, n) {
  assert.equal(records.length, n)
  assert.equal(new Set(records.map((x) => x.member)).size, n)
  assert.ok(
    records.every(
      (x) => x.status === 200 && x.startMs >= 0 && x.endMs >= x.startMs && Number.isFinite(x.endMs),
    ),
  )
  const ok = records.filter((r) => r.code === 200)
  const elapsedMs = Math.max(...records.map((x) => x.endMs))
  const dispatchMs = Math.max(...records.map((x) => x.startMs))
  const firstResponseMs = Math.min(...records.map((x) => x.endMs))
  assert.ok(dispatchMs < firstResponseMs)
  const soldOut = records.filter((x) => x.code === 20001).length
  const duplicate = records.filter((x) => x.code === 20002).length
  assert.deepEqual(summary, {
    elapsedMs,
    dispatchMs,
    firstResponseMs,
    accepted: ok.length,
    soldOut,
    duplicate,
    errors: n - ok.length - soldOut - duplicate,
    acceptedQps: +((ok.length * 1000) / elapsedMs).toFixed(3),
    p95: percentile(records, 0.95),
    p99: percentile(records, 0.99),
    acceptedP99: percentile(ok, 0.99),
  })
}
