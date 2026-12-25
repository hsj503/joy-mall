import { http } from '@/utils/http'

/** 秒杀活动（后端 /portal/seckill/activity/list 返回） */
export interface SeckillActivityVO {
  id: number
  skuId: number
  seckillPrice: number
  stock: number
  startTime: string
  endTime: string
  status: number
}

/** 下单结果：status 0=排队中 1=待支付 2=已支付 3=已关闭 4=失败 */
export interface SeckillResultVO {
  status: number
  orderNo?: string
}

/** 获取秒杀活动列表 */
export const getSeckillActivityListAPI = () => {
  return http<SeckillActivityVO[]>({
    method: 'GET',
    url: '/portal/seckill/activity/list',
  })
}

/** 秒杀下单，返回 0L 表示排队中 */
export const seckillOrderAPI = (activityId: number) => {
  return http<number>({
    method: 'POST',
    url: '/portal/seckill/order',
    params: { activityId },
  })
}

/** 轮询秒杀下单结果 */
export const getSeckillResultAPI = (activityId: number) => {
  return http<SeckillResultVO>({
    method: 'GET',
    url: '/portal/seckill/result',
    params: { activityId },
  })
}
