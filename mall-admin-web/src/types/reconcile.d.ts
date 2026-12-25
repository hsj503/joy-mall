/** 单个活动对账结果 */
export type ReconcileResult = {
  activityId: number
  skuId: number
  configuredStock: number
  validOrderCount: number
  expectedStock: number
  redisStock: number | null
  diff: number | null
  /** OK / OVERSOLD / UNDERSOLD / NOT_WARMED */
  type: string
}

/** 对账报告 */
export type ReconcileReport = {
  checkedAt: string
  totalActivities: number
  abnormalCount: number
  items: ReconcileResult[]
}
