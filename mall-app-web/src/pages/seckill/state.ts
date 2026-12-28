import type { SeckillActivityVO, SeckillResultVO } from '@/apis/seckill'

export type Order = SeckillResultVO & { until: number }

export const orderText = (status: number) =>
  ['排队中', '待支付', '已支付', '已关闭', '失败'][status] ?? '待确认'

export const canPoll = (order: Order | undefined, now: number) =>
  !!order && (order.status === 0 || order.status === 1) && now < order.until

// 查询不到记录时后端也返回 0，只有主动提交过的活动才显示排队中。
export function updateOrder(
  previous: Order | undefined,
  result: SeckillResultVO,
  now: number,
  submitted = false,
): Order | undefined {
  if (!submitted && result.status === 0) return previous
  return {
    status: result.status,
    orderNo: result.orderNo || previous?.orderNo,
    until: previous?.until ?? now + 30000,
  }
}

const parseTime = (value: string) => Date.parse((value || '').trim().replace(' ', 'T'))

function duration(ms: number) {
  const seconds = Math.max(0, Math.ceil(ms / 1000))
  return [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
    .map((n) => String(n).padStart(2, '0'))
    .join(':')
}

export function activityState(item: SeckillActivityVO, now: number) {
  const start = parseTime(item.startTime)
  const end = parseTime(item.endTime)
  const inactive = { canBuy: false, active: false, countdown: '' }
  if (item.status === 3) return { ...inactive, label: '已下架' }
  if (item.status === 2 || now > end) return { ...inactive, label: '已结束' }
  if (!Number.isFinite(start) || !Number.isFinite(end)) return { ...inactive, label: '时间待确认' }
  if (now < start) return { ...inactive, label: '未开始', countdown: '距开始 ' + duration(start - now) }
  if (item.status !== 1) return { ...inactive, label: '未开始' }
  return { active: true, canBuy: item.stock > 0, label: '进行中', countdown: '距结束 ' + duration(end - now) }
}
