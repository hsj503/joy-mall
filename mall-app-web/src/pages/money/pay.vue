<template>
  <view class="pay-page">
    <view class="pay-card">
      <view class="price-box">
        <text>{{ paymentTitle }}</text>
        <text class="price" v-if="canPay">¥{{ Number(orderInfo.payAmount).toFixed(2) }}</text>
        <text class="serial" v-if="orderInfo.orderSn">订单号 {{ orderInfo.orderSn }}</text>
      </view>
      <view v-if="canPay" class="pay-type-list">
        <text class="heading">选择支付方式</text>
        <button
          v-for="method in methods"
          :key="method.id"
          class="type-item"
          :class="{ selected: payType === method.id }"
          :disabled="submitting || (USE_ALIPAY && method.id === 2)"
          @click="handleChangePayType(method.id)"
        >
          <view class="method-icon" :style="{ background: method.color }">
            <JoyIcon :name="method.icon" :size="21" color="#fff" />
          </view>
          <text class="title">{{ method.name }}</text>
          <text v-if="USE_ALIPAY && method.id === 2" class="hint">暂不可用</text>
          <view v-else class="radio">
            <JoyIcon v-if="payType === method.id" name="check" :size="14" color="#fff" />
          </view>
        </button>
        <text v-if="!USE_ALIPAY" class="explain"
          >当前为演示支付，确认后更新订单状态，不会实际扣款。</text
        >
        <button class="mix-btn" :disabled="submitting" @click="handleConfirmPay">
          {{ submitting ? '处理中…' : USE_ALIPAY ? '前往支付宝' : '确认模拟支付' }}
        </button>
      </view>
      <navigator url="/pages/order/order?state=0" open-type="redirect" class="orders"
        >返回我的订单</navigator
      >
    </view>
  </view>
</template>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getOrderDetailAPI, payOrderSuccessAPI } from '@/apis/order'
import type { OmsOrderDetail } from '@/types/order'

// 是否使用支付宝支付（H5端启用，通过环境变量配置）
let USE_ALIPAY = false
// #ifdef H5
USE_ALIPAY = import.meta.env.VITE_USE_ALIPAY === 'true'
// #endif

// ===== 页面数据 =====
// 订单ID
const orderId = ref<number | null>(null)
// 支付方式：1->支付宝；2->微信
const payType = ref(1)
const submitting = ref(false)
const failed = ref(false)
// 订单信息
const orderInfo = ref<Partial<OmsOrderDetail>>({})
const canPay = computed(() => {
  const order = orderInfo.value
  return (
    !failed.value &&
    order.status === 0 &&
    order.deleteStatus === 0 &&
    Number.isFinite(order.payAmount) &&
    Number(order.payAmount) >= (USE_ALIPAY ? 0.01 : 0) &&
    (!USE_ALIPAY || !!order.orderSn)
  )
})
const paymentTitle = computed(() => {
  if (failed.value) return '无法读取订单'
  if (orderInfo.value.status == null) return '正在核对订单…'
  if (canPay.value) return '应付金额'
  if ([1, 2, 3].includes(orderInfo.value.status)) return '订单已支付'
  return '订单当前无法支付'
})

// ===== 数据加载 =====
// 加载订单详情
const loadData = async () => {
  try {
    const res = await getOrderDetailAPI(orderId.value!)
    failed.value = Number(res.data?.id) !== orderId.value || res.data?.status == null
    if (!failed.value) orderInfo.value = res.data
  } catch (e) {
    failed.value = true
  }
}

// ===== 生命周期 =====
// 页面加载
onLoad(async (options: any) => {
  orderId.value = Number(options?.orderId)
  if (!Number.isSafeInteger(orderId.value) || orderId.value <= 0) {
    failed.value = true
    return
  }
  await loadData()
})

// ===== 事件处理方法 =====
// 选择支付方式
const handleChangePayType = (type: number) => {
  payType.value = type
}

// 确认支付
const handleConfirmPay = async () => {
  if (submitting.value || !orderId.value || !canPay.value) return
  submitting.value = true
  // 确认前再次读取，避免停留期间订单已取消、支付或金额发生变化。
  const displayedAmount = orderInfo.value.payAmount
  await loadData()
  if (!canPay.value || displayedAmount !== orderInfo.value.payAmount) {
    submitting.value = false
    if (canPay.value) uni.showToast({ title: '金额已更新，请重新确认', icon: 'none' })
    return
  }
  // #ifdef H5
  if (USE_ALIPAY) {
    if (payType.value != 1) {
      submitting.value = false
      uni.showToast({
        title: '暂不支持微信支付！',
        icon: 'none',
      })
      return
    }
    const apiBaseUrl = import.meta.env.VITE_API_BASE_URL
    const orderSn = encodeURIComponent(orderInfo.value.orderSn!)
    const subject = encodeURIComponent('商城商品订单')
    window.location.href = `${apiBaseUrl}/alipay/webPay?outTradeNo=${orderSn}&subject=${subject}`
    return
  }
  // #endif

  try {
    await payOrderSuccessAPI({
      orderId: orderId.value,
      payType: payType.value,
    })
  } catch {
    // 响应丢失时订单可能已更新，交给结果页查询，避免重复扣库存。
  }
  uni.redirectTo({
    url: '/pages/money/paySuccess?orderId=' + orderId.value,
    fail: () => {
      failed.value = true
    },
  })
}

const methods = [
  { id: 1, name: '支付宝支付', icon: 'credit', color: '#2278ef' },
  { id: 2, name: '微信支付', icon: 'message', color: '#12aa73' },
]
</script>

<style lang="scss" scoped>
.pay-page {
  padding: 24px 16px;
  background: #f5f6f8;
  min-height: calc(100vh - var(--window-top, 0px));
  font-size: 14px;
  color: #181a27;
}
.pay-card {
  border-radius: 22px;
  background: #fff;
  overflow: hidden;
  max-width: 510px;
  margin: auto;
}
.price-box {
  display: flex;
  align-items: center;
  flex-direction: column;
  padding: 36px 12px;
  gap: 8px;
  background: linear-gradient(150deg, #fff0f4, #f5f1ff);
}
.price {
  font-size: 36px;
  font-weight: 700;
  letter-spacing: -1px;
}
.serial,
.hint,
.orders,
.explain {
  color: #727686;
  font-size: 13px;
}
.pay-type-list {
  padding: 24px 20px 0;
}
.heading {
  display: block;
  font-size: 17px;
  font-weight: 700;
  margin-bottom: 18px;
}
.type-item {
  display: flex;
  align-items: center;
  border: 1px solid #edf0f4;
  background: white;
  border-radius: 14px;
  gap: 12px;
  margin-bottom: 12px;
  padding: 14px;
  font-size: 15px;
  line-height: 1.5;
}
.type-item.selected {
  border-color: #f63461;
  background: #fff8fa;
}
.title {
  text-align: left;
  flex: 1;
}
.method-icon {
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: grid;
  place-items: center;
}
.radio {
  width: 19px;
  height: 19px;
  border-radius: 50%;
  border: 1px solid #d5d8de;
  display: grid;
  place-items: center;
}
.selected .radio {
  background: #f63461;
  border-color: #f63461;
}
.explain {
  display: block;
  margin-top: 18px;
  line-height: 1.6;
}
.mix-btn {
  margin: 24px 0 0;
  line-height: 48px;
  color: white;
  background: #f63461;
  font-size: 16px;
  font-weight: 600;
  border-radius: 30px;
}
.mix-btn[disabled] {
  opacity: 0.55;
}
.orders {
  text-align: center;
  padding: 20px;
}
@media (min-width: 900px) {
  .pay-page {
    padding-top: 64px;
    min-height: calc(100vh - var(--joy-top, 0px));
  }
  .pay-type-list {
    padding: 32px 38px 0;
  }
  .pay-card {
    box-shadow: 0 18px 65px #19162408;
  }
}
</style>
