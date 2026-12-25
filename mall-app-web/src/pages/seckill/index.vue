<template>
  <view class="seckill-page">
    <view class="header">
      <text class="title">限时秒杀</text>
      <text class="subtitle">活动数量：{{ activities.length }}</text>
    </view>

    <view v-if="activities.length === 0" class="empty">
      <text>暂无秒杀活动</text>
    </view>

    <view v-for="item in activities" :key="item.id" class="activity-card">
      <view class="card-row">
        <text class="sku">SKU：{{ item.skuId }}</text>
        <text class="price">¥{{ item.seckillPrice }}</text>
      </view>
      <view class="card-row">
        <text class="time">开始：{{ formatTime(item.startTime) }}</text>
        <text class="time">结束：{{ formatTime(item.endTime) }}</text>
      </view>
      <view class="card-row">
        <text class="stock">剩余库存：{{ item.stock }}</text>
        <text class="countdown">{{ countdownText(item) }}</text>
      </view>
      <view class="card-row">
        <text class="status">{{ pollingId === item.id ? pollingText : statusText(item) }}</text>
        <button class="grab-btn" size="mini" :disabled="pollingId === item.id || !isActive(item)" @click="handleGrab(item)">
          {{ pollingId === item.id ? '排队中...' : '立即抢购' }}
        </button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import {
  getSeckillActivityListAPI,
  getSeckillResultAPI,
  seckillOrderAPI,
  type SeckillActivityVO,
} from '@/apis/seckill'

const activities = ref<SeckillActivityVO[]>([])
const now = ref(Date.now())
const pollingId = ref<number | null>(null)
const pollingText = ref('排队中，请勿关闭页面...')
let timer: ReturnType<typeof setInterval> | null = null
let pollTimer: ReturnType<typeof setInterval> | null = null

// 活动是否处于进行中（以后端状态为准，时间仅用于展示）
const isActive = (item: SeckillActivityVO) => item.status === 1

const statusText = (item: SeckillActivityVO) => {
  if (item.status === 0) return '未开始'
  if (item.status === 1) return '进行中'
  if (item.status === 2) return '已结束'
  return '已下架'
}

const parseTime = (value: string) => new Date(value.replace(/-/g, '/')).getTime()

const formatTime = (value: string) => (value ? value.replace('T', ' ') : '')

const countdownText = (item: SeckillActivityVO) => {
  const start = parseTime(item.startTime)
  const end = parseTime(item.endTime)
  if (now.value < start) {
    return `距开始 ${Math.max(0, Math.floor((start - now.value) / 1000))}s`
  }
  if (now.value > end) return '活动已结束'
  return `距结束 ${Math.max(0, Math.floor((end - now.value) / 1000))}s`
}

const loadActivities = async () => {
  try {
    const res = await getSeckillActivityListAPI()
    activities.value = res.data || []
  } catch (e) {
    console.error('加载秒杀活动失败', e)
    uni.showToast({ icon: 'none', title: '加载活动失败' })
  }
}

const stopPolling = () => {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
  pollingId.value = null
}

const startPolling = (activityId: number) => {
  stopPolling()
  pollingId.value = activityId
  let count = 0
  pollTimer = setInterval(async () => {
    count += 1
    try {
      const res = await getSeckillResultAPI(activityId)
      const status = res.data?.status ?? 0
      if (status > 0) {
        const orderNo = res.data?.orderNo || ''
        stopPolling()
        uni.showToast({ icon: 'success', title: `下单成功 ${orderNo}`.slice(0, 20) })
        await loadActivities()
      } else if (count > 30) {
        stopPolling()
        uni.showToast({ icon: 'none', title: '排队超时，请稍后查询' })
      }
    } catch (e) {
      console.error('轮询秒杀结果失败', e)
    }
  }, 1000)
}

const handleGrab = async (item: SeckillActivityVO) => {
  if (!isActive(item)) {
    uni.showToast({ icon: 'none', title: '活动未开始或已结束' })
    return
  }
  try {
    await seckillOrderAPI(item.id)
    pollingText.value = '排队中，请勿关闭页面...'
    startPolling(item.id)
  } catch (e: any) {
    const message = e?.message || '抢购失败，请重试'
    uni.showToast({ icon: 'none', title: message.slice(0, 20) })
  }
}

onLoad(() => {
  loadActivities()
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})

onUnload(() => {
  if (timer) clearInterval(timer)
  stopPolling()
})
</script>

<style scoped>
.seckill-page {
  padding: 24rpx;
  background: #f8f8f8;
  min-height: 100vh;
}
.header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24rpx;
}
.title {
  font-size: 36rpx;
  font-weight: bold;
  color: #fa436a;
}
.subtitle {
  font-size: 24rpx;
  color: #909399;
}
.empty {
  text-align: center;
  color: #909399;
  padding: 80rpx 0;
}
.activity-card {
  background: #fff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
}
.card-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 8rpx 0;
}
.sku,
.time,
.stock,
.status {
  font-size: 26rpx;
  color: #606266;
}
.price {
  font-size: 34rpx;
  color: #fa436a;
  font-weight: bold;
}
.countdown {
  font-size: 26rpx;
  color: #e6a23c;
}
.grab-btn {
  background: #fa436a;
  color: #fff;
  border-radius: 32rpx;
}
</style>
