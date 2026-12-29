<template>
  <view class="seckill-page">
    <view class="hero">
      <image src="/static/joy/alarm.webp" mode="aspectFit" aria-hidden="true" />
      <view class="hero-copy">
        <text class="title">限时秒杀</text>
        <text class="subtitle">每场活动每人限购一件</text>
      </view>
    </view>

    <view v-if="!member.hasLogin" class="empty">
      <view class="symbol"><JoyIcon name="lock" :size="30" color="#f63461" /></view>
      <text class="heading">登录后查看秒杀活动</text>
      <text class="hint">查看剩余库存、参与抢购或查询抢购结果</text>
      <navigator url="/pages/public/login" class="primary">去登录</navigator>
      <navigator url="/pages/index/index" open-type="switchTab" class="browse">先去逛逛</navigator>
    </view>

    <view v-else class="activities">
      <view class="card-row header">
        <text class="heading">活动场次</text>
        <button class="refresh" :disabled="busy" @click="refresh()">
          <JoyIcon name="refresh" :size="15" color="#727686" />刷新库存
        </button>
      </view>
      <view v-if="!cards.length" class="empty">
        <view class="symbol"><JoyIcon name="clock" :size="30" color="#f63461" /></view>
        <text class="heading">
          {{ busy ? '正在加载活动…' : loadError ? '活动加载失败' : '暂无秒杀活动' }}
        </text>
        <button v-if="!busy && loadError" class="primary" @click="refresh()">重新加载</button>
        <navigator v-else-if="!busy" class="primary" open-type="switchTab" url="/pages/index/index">
          去逛逛
        </navigator>
      </view>

      <view v-for="{ item, state, order } in cards" :key="item.id" class="activity-card">
        <view class="card-row">
          <view class="badge" :class="{ active: state.active }">
            <JoyIcon v-if="state.active" name="bolt" :size="14" color="#da244f" filled />
            {{ state.label }}
          </view>
          <text class="countdown">{{ state.countdown }}</text>
        </view>
        <view class="offer">
          <text class="sku">SKU {{ item.skuId }}</text>
          <view class="card-row">
            <text class="price"
              ><text class="currency">¥</text>{{ Number(item.seckillPrice).toFixed(2) }}</text
            >
            <text class="stock"
              >剩余 <text class="quantity">{{ item.stock }}</text> 件</text
            >
          </view>
        </view>
        <view class="window">
          <text>开始　{{ formatTime(item.startTime) }}</text>
          <text>结束　{{ formatTime(item.endTime) }}</text>
        </view>
        <view class="actions">
          <button class="refresh" :disabled="busy" @click="refresh(item.id)">
            {{ order ? '刷新订单' : '查询我的订单' }}
          </button>
          <button
            class="grab-btn"
            :disabled="busy || !state.canBuy || !!order"
            @click="refresh(item.id, true)"
          >
            {{
              submitting === item.id
                ? '提交中…'
                : order
                ? '已参与'
                : !state.active
                ? state.label
                : item.stock
                ? '立即抢购'
                : '已售罄'
            }}
          </button>
        </view>

        <view v-if="order" class="my-order" aria-live="polite">
          <view class="card-row">
            <text>我的订单</text>
            <text class="status" :class="{ pending: order.status < 2 }">
              {{ orderText(order.status) }}
            </text>
          </view>
          <text v-if="order.orderNo" class="serial">{{ order.orderNo }}</text>
          <text v-if="order.status < 2" class="hint">
            {{
              canPoll(order, now) ? '正在自动更新订单和库存' : '自动刷新已结束，请手动查询最新状态'
            }}
          </text>
          <text v-else-if="order.status === 3" class="hint">订单已关闭，本场不可重复抢购</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import JoyIcon from '@/components/JoyIcon.vue'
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
const cards = computed(() =>
  activities.value.map((item) => ({
    item,
    state: activityState(item, now.value),
    order: orders.value[item.id],
  })),
)
const formatTime = (value: string) => (value || '待确认').replace('T', ' ').slice(0, 19)

let timer: ReturnType<typeof setInterval> | undefined
let generation = 0
let owner: number | undefined

// 同一时间只发起一轮请求。活动列表只提供公共库存，个人订单必须单独查询。
async function refresh(id?: number, submit = false) {
  if (!member.hasLogin || busy.value || !timer) return
  const current = generation
  busy.value = true
  try {
    let ids =
      id == null
        ? Object.keys(orders.value)
            .map(Number)
            .filter((key) => canPoll(orders.value[key], Date.now()))
        : [id]
    if (submit && id != null) {
      const item = activities.value.find((a) => a.id === id)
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
  if (!member.hasLogin) {
    activities.value = []
    loadError.value = false
    return
  }
  now.value = Date.now()
  timer = setInterval(() => {
    now.value = Date.now()
    if (Object.values(orders.value).some((order) => canPoll(order, now.value))) void refresh()
  }, 1000)
  void refresh()
})
onHide(stop)
onUnload(stop)
</script>

<style scoped>
.seckill-page {
  max-width: 680px;
  margin: 0 auto;
  padding: 16px 16px calc(28px + env(safe-area-inset-bottom));
  display: grid;
  gap: 16px;
  grid-template-columns: minmax(0, 1fr);
}
.hero {
  position: relative;
  display: flex;
  align-items: center;
  isolation: isolate;
  border-radius: 20px;
  padding: 22px;
  min-height: 128px;
  background: linear-gradient(115deg, #ffe2e6, #ffece3);
}
.hero image {
  position: absolute;
  top: 7%;
  right: 2%;
  width: 39%;
  height: 86%;
  mix-blend-mode: multiply;
}
.hero-copy {
  position: relative;
}
.title,
.subtitle,
.hint,
.serial {
  display: block;
}
.title {
  font-size: 26px;
  font-weight: 800;
  letter-spacing: -1px;
}
.subtitle {
  color: #854454;
  font-size: 13px;
  margin-top: 7px;
}
.card-row,
.badge,
.symbol,
button,
.primary,
.empty {
  display: flex;
  align-items: center;
  justify-content: center;
}
.card-row {
  justify-content: space-between;
  gap: 8px;
}
.heading {
  font-size: 19px;
  font-weight: 700;
}
button,
.primary {
  padding: 0;
  margin: 0;
  gap: 6px;
  border-radius: 32px;
  font-size: 14px;
  line-height: 1.4;
  height: 44px;
  font-weight: 600;
}
button::after {
  border: 0;
}
.header .refresh,
.header .refresh[disabled] {
  background: transparent;
  font-size: 13px;
  font-weight: 400;
  color: #666c7e;
}
.activity-card,
.empty {
  padding: 20px;
  background: #fff;
  border-radius: 20px;
}
.empty {
  flex-direction: column;
  text-align: center;
  min-height: 328px;
}
.symbol {
  height: 64px;
  width: 64px;
  margin-bottom: 16px;
  background: #fff0f4;
  border-radius: 50%;
}
.primary {
  margin-top: 22px;
  width: 164px;
}
.browse {
  padding: 14px;
  font-size: 13px;
  color: #666c7e;
}
.activity-card {
  margin-top: 10px;
  font-variant-numeric: tabular-nums;
}
.badge {
  gap: 3px;
  font-size: 13px;
  font-weight: 600;
  padding: 5px 10px;
  border-radius: 16px;
  color: #666c7e;
  background: #f5f6f8;
}
.active {
  color: #da244f;
  background: #fff0f4;
}
.countdown {
  font-weight: 600;
  font-size: 14px;
}
.offer {
  margin: 22px 0 14px;
}
.sku,
.quantity,
.status {
  font-weight: 700;
  color: #181a27;
}
.price {
  font-size: 32px;
  letter-spacing: -1px;
  font-weight: 700;
  color: #f63461;
}
.currency {
  margin-right: 3px;
  font-size: 20px;
}
.stock,
.hint,
.serial,
.window {
  font-size: 13px;
  color: #666c7e;
  line-height: 1.65;
}
.window {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 24px;
  border-top: 1px solid #f0f1f4;
  padding-top: 14px;
}
.actions {
  margin-top: 20px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.refresh {
  background: #f5f6f8;
  color: #181a27;
}
.primary,
.grab-btn {
  color: white;
  background: #f63461;
}
.grab-btn[disabled],
.actions .refresh[disabled] {
  color: #727686;
  background: #f5f6f8;
}
.my-order {
  margin-top: 18px;
  background: #f7f8fa;
  padding: 16px;
  border-radius: 14px;
  font-size: 14px;
  font-weight: 600;
}
.pending {
  color: #da244f;
}
.serial,
.hint {
  margin-top: 6px;
  font-weight: 400;
  overflow-wrap: anywhere;
}
@media (min-width: 900px) {
  .seckill-page {
    grid-template-columns: minmax(280px, 35%) minmax(0, 1fr);
    max-width: 1100px;
    width: calc(100% - 64px);
    align-items: start;
    gap: 24px;
    padding: 36px 0 64px;
  }
  .hero {
    position: sticky;
    top: calc(var(--joy-top, 0px) + 36px);
    padding: 36px;
    min-height: 418px;
    align-items: flex-start;
    border-radius: 26px;
  }
  .hero image {
    top: auto;
    bottom: 5%;
    right: 6%;
    width: 88%;
    height: 60%;
  }
  .title {
    font-size: 36px;
  }
  .subtitle {
    font-size: 16px;
  }
  .heading {
    font-size: 24px;
  }
  .empty {
    min-height: 418px;
  }
  .activity-card {
    padding: 28px;
    margin-top: 16px;
  }
  .price {
    font-size: 40px;
  }
  .stock,
  .countdown,
  .header .refresh {
    font-size: 15px;
  }
  .actions {
    margin-top: 28px;
  }
  .primary,
  button {
    height: 48px;
    font-size: 16px;
  }
}
@media (hover: hover) {
  .primary:hover,
  .grab-btn:not([disabled]):hover {
    background: #dd234f;
  }
  .refresh:not([disabled]):hover,
  .browse:hover {
    color: #da244f;
  }
}
</style>
