import http from '@/utils/http'

/** 后台秒杀活动 */
export interface SeckillActivity {
  id?: number
  skuId: number
  seckillPrice: number
  stock: number
  startTime: string
  endTime: string
  status?: number
}

/** 活动列表 */
export function getSeckillActivityListAPI() {
  return http<SeckillActivity[]>({
    url: '/admin/seckill/activity/list',
    method: 'get',
  })
}

/** 新建活动 */
export function createSeckillActivityAPI(data: SeckillActivity) {
  return http<number>({
    url: '/admin/seckill/activity',
    method: 'post',
    data,
  })
}

/** 编辑活动 */
export function updateSeckillActivityAPI(data: SeckillActivity) {
  return http<number>({
    url: '/admin/seckill/activity',
    method: 'put',
    data,
  })
}

/** 上架并预热库存 */
export function onlineSeckillActivityAPI(id: number) {
  return http<boolean>({
    url: `/admin/seckill/activity/${id}/online`,
    method: 'post',
  })
}
