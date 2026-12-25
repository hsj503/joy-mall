import http from '@/utils/http'
import type { ReconcileReport } from '@/types/reconcile'

/** 查询对账报告 */
export function getReconcileReportAPI() {
  return http<ReconcileReport>({
    url: '/admin/seckill/reconcile',
    method: 'get',
  })
}
