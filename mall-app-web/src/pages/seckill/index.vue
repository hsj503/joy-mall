<template>
  <view class="seckill-page">
    <view class="header">
      <view>
        <text class="title">限时抢购</text>
        <text class="subtitle">每场活动每人限购一件</text>
      </view>
      <button class="refresh" :disabled="busy" @click="refresh()">刷新库存</button>
    </view>

    <view v-if="!cards.length" class="empty">
      {{ busy ? '正在加载活动…' : loadError ? '活动加载失败，请刷新重试' : '暂无秒杀活动' }}
    </view>

    <view v-for="{ item, state, order } in cards" :key="item.id" class="activity-card">
      <view class="card-row">
        <text class="badge" :class="{ active: state.active }">{{ state.label }}</text>
        <text class="countdown">{{ state.countdown }}</text>
      </view>
      <view class="card-row offer">
        <view>
          <text class="sku">SKU {{ item.skuId }}</text>
          <text class="price">¥{{ Number(item.seckillPrice).toFixed(2) }}</text>
        </view>
        <text class="stock">剩余库存 {{ item.stock }} 件</text>
      </view>
      <view class="window">
        <text>开始 {{ formatTime(item.startTime) }}</text>
        <text>结束 {{ formatTime(item.endTime) }}</text>
      </view>
      <view class="card-row actions">
        <button class="refresh" :disabled="busy" @click="refresh(item.id)">
          {{ order ? '刷新订单' : '查询我的订单' }}
        </button>
        <button
          class="grab-btn"
          :disabled="busy || !state.canBuy || !!order"
          @click="refresh(item.id, true)"
        >
          {{ submitting === item.id ? '提交中…' : order ? '已参与' : !state.active ? state.label : item.stock ? '立即抢购' : '已售罄' }}
        </button>
      </view>

      <view v-if="order" class="my-order">
        <view class="card-row">
          <text>我的订单</text>
          <text class="status" :class="{ pending: order.status < 2 }">
            {{ orderText(order.status) }}
          </text>
        </view>
        <text v-if="order.orderNo" class="serial">{{ order.orderNo }}</text>
        <text v-if="order.status < 2" class="hint">
          {{ canPoll(order, now) ? '正在自动更新订单和库存' : '自动刷新已结束，请手动查询最新状态' }}
        </text>
        <text v-else-if="order.status === 3" class="hint">订单已关闭，本场不可重复抢购</text>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onHide, onPullDownRefresh, onShow, onUnload } from '@dcloudio/uni-app'
import {
  getSeckillActivityListAPI,
  getSeckillResultAPI,
  seckillOrderAPI,
  type SeckillActivityVO,
} from '@/apis/seckill'
import { activityState, canPoll, orderText, updateOrder, type Order } from './state'
import { useMemberStore } from '@/stores/member'

const member = useMemberStore()
const activities = ref<SeckillActivityVO[]>([])
const orders = ref<Record<number, Order>>({})
const now = ref(Date.now())
const busy = ref(false)
const loadError = ref(false)
const submitting = ref<number>()
const cards = computed(() => activities.value.map(item => ({
  item,
  state: activityState(item, now.value),
  order: orders.value[item.id],
})))
const formatTime = (value: string) => (value || '待确认').replace('T', ' ').slice(0, 19)

let timer: ReturnType<typeof setInterval> | undefined
let generation = 0
let owner: number | undefined

// 同一时间只发起一轮请求。活动列表只提供公共库存，个人订单必须单独查询。
async function refresh(id?: number, submit = false) {
  if (busy.value || !timer) return
  const current = generation
  busy.value = true
  try {
    let ids = id == null
      ? Object.keys(orders.value).map(Number).filter(key => canPoll(orders.value[key], Date.now()))
      : [id]
    if (submit && id != null) {
      const item = activities.value.find(a => a.id === id)
      if (!item || orders.value[id] || !activityState(item, Date.now()).canBuy) return
      submitting.value = id
      try {
        await seckillOrderAPI(id)
        if (current !== generation) return
        orders.value[id] = updateOrder(undefined, { status: 0 }, Date.now(), true)!
        ids = []
      } catch (error) {
        if (current !== generation) return
        // 发布确认超时或重复下单时查一次订单，避免将不确定结果显示为下单成功。
        const code = (error as { data?: { code?: number } })?.data?.code
        if (code !== 20002 && code !== 20004) return
      }
    }

    for (const key of ids) {
      if (current !== generation) return
      const res = await getSeckillResultAPI(key)
      if (current !== generation) return
      const order = updateOrder(orders.value[key], res.data, Date.now())
      if (order) orders.value[key] = order
      else if (!submit) uni.showToast({ icon: 'none', title: '暂未查询到订单' })
    }
    const res = await getSeckillActivityListAPI()
    if (current !== generation) return
    activities.value = res.data || []
    loadError.value = false
  } catch {
    // http 拦截器已提示错误。保留已有状态，失败同样受轮询截止时间约束。
    if (current === generation) loadError.value = true
  } finally {
    if (current === generation) {
      busy.value = false
      submitting.value = undefined
    }
  }
}

onPullDownRefresh(async () => {
  await refresh()
  uni.stopPullDownRefresh()
})

function stop() {
  generation++
  clearInterval(timer)
  timer = undefined
  busy.value = false
  submitting.value = undefined
}

onShow(() => {
  stop()
  if (owner !== member.memberInfo?.id) {
    owner = member.memberInfo?.id
    orders.value = {}
  }
  now.value = Date.now()
  timer = setInterval(() => {
    now.value = Date.now()
    if (Object.values(orders.value).some(order => canPoll(order, now.value))) void refresh()
  }, 1000)
  void refresh()
})
onHide(stop)
onUnload(stop)
</script>

<style scoped>
.seckill-page {
  min-height: 100vh;
  padding: 36rpx 28rpx;
  box-sizing: border-box;
  background: linear-gradient(180deg, #ffedf1, #f7f7fa 450rpx);
  color: #252432;
}
.header, .card-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.title, .subtitle, .price, .window text, .hint, .serial {
  display: block;
}
.title { font-size: 44rpx; font-weight: 700; }
.subtitle, .hint, .serial, .sku, .window, .countdown, .stock {
  color: #716b76;
  font-size: 24rpx;
  line-height: 1.7;
}
.subtitle, .serial { margin-top: 8rpx; }
.empty { text-align: center; padding: 100rpx 0; color: #716b76; }
.activity-card {
  background: white;
  border-radius: 28rpx;
  padding: 32rpx;
  margin-top: 28rpx;
  box-shadow: 0 10rpx 34rpx #32263709;
}
.badge {
  font-size: 24rpx;
  padding: 6rpx 18rpx;
  border-radius: 24rpx;
  color: #716b76;
  background: #f5f5f7;
}
.active { color: #ce2c53; background: #fff0f4; }
.countdown, .price, .stock { font-variant-numeric: tabular-nums; }
.countdown { color: #413942; }
.offer { margin: 34rpx 0 20rpx; align-items: flex-end; }
.price { font-weight: 700; font-size: 54rpx; color: #ed365f; }
.stock { margin-bottom: 6rpx; font-size: 27rpx; }
.window { border-bottom: 1px solid #f2eef0; padding-bottom: 24rpx; }
.actions { margin-top: 24rpx; }
button { margin: 0; border-radius: 50rpx; font-size: 26rpx; line-height: 76rpx; }
button::after { border: 0; }
.refresh, .refresh[disabled] { background: transparent; color: #d13355; padding: 0; }
.grab-btn { color: white; background: #fa436a; min-width: 230rpx; font-weight: 600; }
.grab-btn[disabled] { color: #77717a; background: #f4f3f5; }
.my-order {
  margin-top: 28rpx;
  background: #faf8f9;
  padding: 24rpx;
  border-radius: 16rpx;
  font-size: 28rpx;
}
.status { font-weight: 600; }
.pending { color: #d13355; }
.serial { word-break: break-all; }
</style>
