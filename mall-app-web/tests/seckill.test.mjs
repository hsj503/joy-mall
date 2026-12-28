import test from 'node:test'
import assert from 'node:assert/strict'
import { activityState, canPoll, orderText, updateOrder } from '../src/pages/seckill/state.ts'

const activity = {
  status: 1,
  stock: 2,
  startTime: '2026-12-28T10:00:00',
  endTime: '2026-12-28 11:00:00',
}
const now = new Date(2026, 11, 28, 10, 58, 30).getTime()

test('activity time, availability and personal order are independent', () => {
  assert.equal(activityState(activity, now).countdown, '距结束 00:01:30')
  assert.equal(activityState({ ...activity, stock: 0 }, now).canBuy, false)
  assert.equal(activityState({ ...activity, status: 0 }, now).label, '未开始')
  assert.equal(activityState(activity, now + 91000).label, '已结束')
  assert.equal(activityState({ ...activity, endTime: 'bad' }, now).canBuy, false)
  assert.deepEqual([0, 1, 2, 3, 4].map(orderText), ['排队中', '待支付', '已支付', '已关闭', '失败'])
})

test('a zero result is not proof that a visitor joined the queue', () => {
  assert.equal(updateOrder(undefined, { status: 0 }, now), undefined)
  const queued = updateOrder(undefined, { status: 0 }, now, true)
  assert.ok(canPoll(queued, now))
  assert.ok(!canPoll(queued, now + 30000))
})

test('a missing end time cannot enable purchase or break the entire activity list', () => {
  assert.equal(activityState({ ...activity, endTime: null }, now).canBuy, false)
})

test('a temporarily missing order does not reset a pending order or its deadline', () => {
  const pending = updateOrder(undefined, { status: 1, orderNo: 'example' }, now)
  assert.deepEqual(updateOrder(pending, { status: 0 }, now + 3000), pending)
  assert.equal(canPoll(updateOrder(pending, { status: 0 }, now + 30000), now + 30000), false)
})

test('unpaid orders continue refreshing without extending the 30-second deadline', () => {
  const first = updateOrder(undefined, { status: 1, orderNo: 'example' }, now)
  const next = updateOrder(first, { status: 1 }, now + 10000)
  assert.equal(next.orderNo, 'example')
  assert.ok(canPoll(next, now + 11000))
  assert.ok(!canPoll(next, now + 30000))
  for (const status of [2, 3, 4]) {
    const done = updateOrder(next, { status }, now + 12000)
    assert.equal(done.status, status)
    assert.equal(canPoll(done, now + 13000), false)
  }
})
