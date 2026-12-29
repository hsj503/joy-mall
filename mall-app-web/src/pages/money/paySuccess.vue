<template>
  <view class="result">
    <view class="content">
      <view class="badge" :class="{ success: confirmed }">
        <JoyIcon
          :name="confirmed ? 'check' : 'credit'"
          :size="42"
          :color="confirmed ? '#13855a' : '#f63461'"
        />
      </view>
      <text class="tit">{{ payText }}</text>
      <text class="sub">{{
        confirmed
          ? USE_ALIPAY
            ? '支付宝已确认交易，请在我的订单中核对进度。'
            : '已完成模拟支付，未实际扣款。'
          : '请在我的订单中核对最新状态。'
      }}</text>
      <view class="btn-group">
        <navigator url="/pages/order/order?state=0" open-type="redirect" class="mix-btn"
          >查看订单</navigator
        >
        <navigator url="/pages/index/index" open-type="switchTab" class="mix-btn hollow"
          >返回首页</navigator
        >
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { fetchAliapyStatusAPI, getOrderDetailAPI } from '@/apis/order'

// 是否使用支付宝支付（H5端启用，通过环境变量配置）
let USE_ALIPAY = false
// #ifdef H5
USE_ALIPAY = import.meta.env.VITE_USE_ALIPAY === 'true'
// #endif

// ===== 页面数据 =====
// 支付结果文字
const payText = ref('正在查询支付结果')
const confirmed = computed(() => payText.value === '支付成功')

// ===== 数据加载 =====
// 查询支付宝交易状态
const loadData = async (outTradeNo: string) => {
  try {
    const res = await fetchAliapyStatusAPI({ outTradeNo })
    const tradeStatus = res.data
    payText.value = ['TRADE_SUCCESS', 'TRADE_FINISHED'].includes(tradeStatus)
      ? '支付成功'
      : '暂未确认支付'
  } catch (e) {
    console.error('查询支付宝状态失败', e)
    payText.value = '暂未确认支付'
  }
}

// ===== 生命周期 =====
// 页面加载
onLoad(async (options) => {
  if (USE_ALIPAY && options?.out_trade_no) {
    await loadData(options.out_trade_no)
    return
  }
  const orderId = Number(options?.orderId)
  if (!USE_ALIPAY && Number.isSafeInteger(orderId) && orderId > 0) {
    try {
      const { data } = await getOrderDetailAPI(orderId)
      if (
        Number(data?.id) === orderId &&
        data.deleteStatus === 0 &&
        [1, 2, 3].includes(data.status)
      ) {
        payText.value = '支付成功'
        return
      }
    } catch {
      // 未取得订单状态时，不能仅凭页面跳转判断已支付。
    }
  }
  payText.value = '暂未确认支付'
})
</script>

<style scoped>
.result {
  background: #f5f6f8;
  min-height: calc(100vh - var(--window-top, 0px));
  padding: 36px 16px;
  color: #181a27;
}
.content {
  padding: 42px 24px;
  max-width: 510px;
  margin: auto;
  border-radius: 22px;
  display: flex;
  flex-direction: column;
  align-items: center;
  background: white;
}
.badge {
  width: 90px;
  height: 90px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: #fff0f4;
}
.success {
  background: #e2f7ef;
}
.tit {
  font-size: 24px;
  font-weight: 700;
  margin-top: 24px;
}
.sub {
  font-size: 14px;
  color: #727686;
  text-align: center;
  line-height: 1.7;
  margin-top: 12px;
}
.btn-group {
  display: flex;
  gap: 12px;
  width: 100%;
  max-width: 350px;
  margin-top: 32px;
}
.mix-btn {
  flex: 1;
  text-align: center;
  font-size: 15px;
  font-weight: 600;
  line-height: 46px;
  border-radius: 30px;
  background: #f63461;
  color: white;
}
.hollow {
  background: #f5f6f8;
  color: #181a27;
}
@media (min-width: 900px) {
  .result {
    padding-top: 68px;
    min-height: calc(100vh - var(--joy-top, 0px));
  }
  .content {
    padding: 58px 32px;
  }
}
</style>
