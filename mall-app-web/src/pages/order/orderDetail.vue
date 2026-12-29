<template>
  <view class="content"
    ><view class="inner" v-if="order.id">
      <view class="heading">订单详情</view>
      <view class="status-section">
        <JoyIcon :name="orderStatus.icon" :size="27" color="#d82a56" />
        <text class="label-text">{{ orderStatus.text }}</text>
      </view>
      <!-- 地址 -->
      <view class="address-section">
        <view class="order-content">
          <JoyIcon name="location" :size="22" color="#f63461" />
          <view class="cen">
            <view class="top">
              <text class="name">{{ order.receiverName }}</text>
              <text class="mobile">{{ order.receiverPhone }}</text>
            </view>
            <text class="address"
              >{{ order.receiverProvince }} {{ order.receiverCity }} {{ order.receiverRegion }}
              {{ order.receiverDetailAddress }}</text
            >
          </view>
        </view>
      </view>

      <view class="goods-section">
        <view class="g-header">
          <text class="name">商品信息</text>
        </view>
        <!-- 商品列表 -->
        <view class="g-item" v-for="item in order.orderItemList" :key="item.id">
          <image :src="item.productPic"></image>
          <view class="right">
            <text class="title clamp">{{ item.productName }}</text>
            <text class="spec">{{ formatProductAttr(item.productAttr) }}</text>
            <text class="promotion clamp">{{ item.promotionName }}</text>
            <view class="price-box">
              <text class="price">￥{{ item.productPrice }}</text>
              <text class="number">x {{ item.productQuantity }}</text>
            </view>
          </view>
        </view>
      </view>

      <view class="yt-list" v-if="order.deliveryCompany || order.deliverySn">
        <view class="yt-list-cell">
          <text class="cell-tit">物流信息</text>
          <text class="cell-tip" selectable
            >{{ order.deliveryCompany }} {{ order.deliverySn }}</text
          >
        </view>
      </view>
      <!-- 金额明细 -->
      <view class="yt-list">
        <view class="yt-list-cell">
          <text class="cell-tit clamp">商品合计</text>
          <text class="cell-tip">￥{{ order.totalAmount }}</text>
        </view>
        <view class="yt-list-cell">
          <text class="cell-tit clamp">运费</text>
          <text class="cell-tip">￥{{ order.freightAmount }}</text>
        </view>
        <view class="yt-list-cell">
          <text class="cell-tit clamp">活动优惠</text>
          <text class="cell-tip red">-￥{{ order.promotionAmount }}</text>
        </view>
        <view class="yt-list-cell">
          <text class="cell-tit clamp">优惠券</text>
          <text class="cell-tip red">-￥{{ order.couponAmount }}</text>
        </view>
        <view class="yt-list-cell">
          <text class="cell-tit clamp">积分抵扣</text>
          <text class="cell-tip red">-￥{{ order.integrationAmount }}</text>
        </view>
        <view class="yt-list-cell desc-cell">
          <text class="cell-tit clamp">备注</text>
          <text class="cell-tip">{{ order.note || '—' }}</text>
        </view>
      </view>

      <!-- 订单明细 -->
      <view class="yt-list">
        <view class="yt-list-cell">
          <text class="cell-tit clamp">订单编号</text>
          <text class="cell-tip">{{ order.orderSn }}</text>
        </view>
        <view class="yt-list-cell">
          <text class="cell-tit clamp">提交时间</text>
          <text class="cell-tip">{{ formatDateTime(order.createTime) }}</text>
        </view>
        <view class="yt-list-cell">
          <text class="cell-tit clamp">支付方式</text>
          <text class="cell-tip">{{ formatPayType(order.payType) }}</text>
        </view>
        <view
          class="yt-list-cell"
          v-if="order.status === 1 || order.status === 2 || order.status === 3"
        >
          <text class="cell-tit clamp">实付金额</text>
          <text class="cell-tip">￥{{ order.payAmount }}</text>
        </view>
        <view
          class="yt-list-cell"
          v-if="order.status === 1 || order.status === 2 || order.status === 3"
        >
          <text class="cell-tit clamp">付款时间</text>
          <text class="cell-tip">{{ formatDateTime(order.paymentTime) }}</text>
        </view>
      </view>

      <!-- 底部 -->
      <view class="footer" v-if="order.status === 0 || order.status === 2">
        <view class="action-box" v-if="order.status === 0">
          <button class="action-btn" @click="handleCancelOrder(order.id)">取消订单</button>
          <button class="action-btn recom" @click="handlePayOrder(order.id)">立即付款</button>
        </view>
        <view class="action-box" v-if="order.status === 2">
          <button class="action-btn recom" @click="handleReceiveOrder(order.id)">确认收货</button>
        </view>

        <view class="price-content" v-if="order.status === 0">
          <text>应付金额</text>
          <text class="price-tip">￥</text>
          <text class="price">{{ order.payAmount }}</text>
        </view>
      </view>
    </view>
    <view v-else class="loading">{{ failed ? '订单暂不可用' : '加载中…' }}</view>
  </view></template
>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { formatDate } from '@/utils/date'
import { getOrderDetailAPI, cancelUserOrderAPI, confirmReceiveOrderAPI } from '@/apis/order'
import type { OmsOrderDetail } from '@/types/order'

// ===== 页面数据 =====
// 订单ID
const orderId = ref<number>(0)
// 订单详情
const order = ref<OmsOrderDetail>({} as OmsOrderDetail)
// 订单状态信息
const failed = ref(false)
const orderStatus = ref<{ text: string; icon: string }>({ text: '', icon: 'bag' })

// ===== loadData =====
// 加载订单详情
const loadData = async () => {
  try {
    const res = await getOrderDetailAPI(orderId.value)
    if (!res.data) {
      failed.value = true
      return
    }
    order.value = res.data
    setOrderStatus(order.value.status)
  } catch (e) {
    failed.value = true
  }
}

// ===== onLoad =====
// 页面加载
onLoad((options) => {
  if (options?.orderId) {
    orderId.value = +options.orderId
    loadData()
  } else {
    failed.value = true
  }
})

// ===== 事件处理方法 =====

// 取消订单
const handleCancelOrder = (id: number) => {
  uni.showModal({
    title: '提示',
    content: '是否要取消该订单？',
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '请稍后' })
        try {
          await cancelUserOrderAPI(id)
          uni.hideLoading()
          loadData()
        } catch (e) {
          uni.hideLoading()
          console.error('取消订单失败', e)
        }
      }
    },
  })
}

// 支付订单
const handlePayOrder = (id: number) => {
  uni.redirectTo({
    url: `/pages/money/pay?orderId=${id}`,
  })
}

// 确认收货
const handleReceiveOrder = (id: number) => {
  uni.showModal({
    title: '提示',
    content: '是否要确认收货？',
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '请稍后' })
        try {
          await confirmReceiveOrderAPI(id)
          uni.hideLoading()
          loadData()
        } catch (e) {
          uni.hideLoading()
          console.error('确认收货失败', e)
        }
      }
    },
  })
}

// ===== 其他方法 =====

// 设置订单状态信息
const setOrderStatus = (status: number) => {
  const states = [
    { text: '等待付款', icon: 'credit' },
    { text: '等待发货', icon: 'box' },
    { text: '等待收货', icon: 'truck' },
    { text: '交易完成', icon: 'check' },
    { text: '交易关闭', icon: 'close' },
  ]
  orderStatus.value = states[status] || { text: '订单状态待确认', icon: 'bag' }
}

// 格式化商品属性
const formatProductAttr = (jsonAttr: string): string => {
  try {
    return JSON.parse(jsonAttr)
      .map((attr: { value: string }) => attr.value)
      .join(' · ')
  } catch {
    return jsonAttr
  }
}

// 格式化日期时间
const formatDateTime = (time: string | null | undefined): string => {
  if (time == null || time === '') {
    return '—'
  }
  const date = new Date(time)
  return formatDate(date, 'yyyy-MM-dd hh:mm:ss')
}

// 格式化支付方式
const formatPayType = (payType: number): string => {
  const payTypeMap: Record<number, string> = {
    0: '未支付',
    1: '支付宝支付',
    2: '微信支付',
  }
  return payTypeMap[payType] || ''
}
</script>

<style scoped lang="scss">
.content {
  min-height: calc(100vh - var(--joy-top, 0px) - var(--window-top, 0px));
  background: #f5f6f8;
  padding: 16px;
  color: #181a27;
}
.inner {
  max-width: 720px;
  margin: auto;
}
.heading {
  display: none;
  font-size: 28px;
  font-weight: 750;
  margin-bottom: 22px;
}
button {
  margin: 0;
  background: none;
  padding: 0;
  color: inherit;
  line-height: 1.5;
  font-size: 14px;
  cursor: pointer;
}
@media (min-width: 900px) {
  .content {
    padding: 36px 32px;
  }
  .heading {
    display: block;
  }
}
.inner {
  display: grid;
  gap: 14px;
  max-width: 880px;
}
.heading {
  margin-bottom: 8px;
}
.status-section,
.order-content,
.g-item,
.price-box,
.yt-list-cell,
.footer,
.action-box {
  display: flex;
  align-items: center;
  gap: 14px;
}
.status-section,
.address-section,
.goods-section,
.yt-list,
.footer {
  padding: 20px;
  border-radius: 18px;
  background: white;
  min-width: 0;
}
.status-section {
  background: linear-gradient(120deg, #ffe5ed, #e9e4ff);
  font-size: 21px;
  font-weight: 700;
}
.top,
.g-header {
  font-size: 16px;
  font-weight: 600;
}
.mobile {
  margin-left: 10px;
  font-size: 14px;
}
.address,
.spec,
.promotion {
  display: block;
  margin-top: 6px;
  color: #727686;
  font-size: 13px;
  line-height: 1.6;
}
.g-item {
  margin-top: 18px;
}
.g-item image {
  width: 86px;
  height: 86px;
  flex: none;
  border-radius: 12px;
}
.right,
.cen {
  min-width: 0;
  flex: 1;
  overflow-wrap: anywhere;
}
.title {
  font-size: 15px;
  font-weight: 600;
}
.price-box,
.yt-list-cell {
  justify-content: space-between;
  font-size: 14px;
}
.price-box {
  font-weight: 600;
}
.number,
.cell-tit {
  color: #727686;
  font-weight: 400;
  flex: none;
}
.cell-tip {
  overflow-wrap: anywhere;
  text-align: right;
}
.red,
.price-content {
  color: #d8214b;
}
.yt-list-cell + .yt-list-cell {
  margin-top: 17px;
}
.footer {
  position: sticky;
  bottom: 0;
  z-index: 2;
  flex-wrap: wrap;
  flex-direction: row-reverse;
  justify-content: space-between;
  padding: 14px 18px calc(14px + env(safe-area-inset-bottom));
  box-shadow: 0 -3px 18px #181a2708;
}
.action-btn {
  padding: 9px 15px;
  border-radius: 26px;
  border: 1px solid #e3e3eb;
}
.recom {
  background: #f63461;
  border-color: #f63461;
  color: white;
}
.price-content {
  font-size: 14px;
}
.price {
  font-weight: 700;
  font-size: 17px;
}
.loading {
  text-align: center;
  color: #727686;
  padding-top: 20vh;
}
</style>
