<template>
  <view class="content">
    <view class="section-title">我的订单</view>
    <view class="navbar">
      <button
        v-for="(item, index) in navList"
        :key="item.state"
        class="nav-item"
        :class="{ current: tabCurrentIndex === index }"
        @click="changeTab(index)"
      >
        {{ item.text }}
      </button>
    </view>
    <swiper
      :current="tabCurrentIndex"
      class="swiper-box"
      :duration="240"
      @change="handleSwiperChange"
    >
      <swiper-item v-for="(tab, index) in navList" :key="tab.state">
        <scroll-view
          v-if="tabCurrentIndex === index"
          class="list-scroll-content"
          scroll-y
          @scrolltolower="loadData('add')"
        >
          <view v-if="!orderList.length" class="empty">
            <view class="empty-icon"><JoyIcon name="bag" :size="37" color="#f63461" /></view>
            <text>{{
              failed
                ? '订单加载失败'
                : loadingType === 'loading'
                ? '正在获取订单'
                : '还没有相关订单'
            }}</text>
            <button v-if="failed" class="action-btn" @click="loadData()">重新加载</button>
            <button v-else-if="loadingType !== 'loading'" class="action-btn recom" @click="shop"
              >去逛逛</button
            >
          </view>
          <view v-for="item in orderList" :key="item.id" class="order-item">
            <view class="i-top">
              <text class="time">{{ formatDateTime(item.createTime) }}</text>
              <text class="state">{{ formatStatus(item.status) }}</text>
              <button
                v-if="item.status === 3 || item.status === 4"
                class="delete"
                aria-label="删除订单"
                @click="handleDeleteOrder(item.id)"
              >
                <JoyIcon name="trash" :size="18" color="#727686" />
              </button>
            </view>
            <view
              v-for="line in item.orderItemList"
              :key="line.id"
              class="goods-box-single"
              @click="handleShowOrderDetail(item.id)"
            >
              <image class="goods-img" :src="line.productPic" mode="aspectFit" />
              <view class="right">
                <text class="title ellipsis">{{ line.productName }}</text>
                <text class="attr-box clamp">{{ formatProductAttr(line.productAttr) }}</text>
                <view class="price-line"
                  ><text>¥{{ line.productPrice }}</text
                  >× {{ line.productQuantity }}</view
                >
              </view>
            </view>
            <view class="price-box">
              共 {{ calcTotalQuantity(item) }} 件
              <text>{{
                item.status === 0 ? '应付款' : item.status === 4 ? '订单金额' : '实付款'
              }}</text>
              <text class="price">¥{{ item.payAmount }}</text>
            </view>
            <view class="action-box">
              <button class="action-btn" @click="handleShowOrderDetail(item.id)">订单详情</button>
              <button
                v-if="item.status === 0"
                class="action-btn"
                @click="handleCancelOrder(item.id)"
                >取消订单</button
              >
              <button
                v-if="item.status === 0"
                class="action-btn recom"
                @click="handlePayOrder(item.id)"
                >立即付款</button
              >
              <button
                v-if="item.status === 2"
                class="action-btn recom"
                @click="handleReceiveOrder(item.id)"
                >确认收货</button
              >
            </view>
          </view>
          <button
            v-if="orderList.length && loadingType !== 'noMore'"
            class="load"
            @click="loadData('add')"
          >
            {{ loadingType === 'loading' ? '加载中…' : '加载更多' }}
          </button>
        </scroll-view>
      </swiper-item>
    </swiper>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { formatDate } from '@/utils/date'
import {
  getOrderListAPI,
  cancelUserOrderAPI,
  confirmReceiveOrderAPI,
  deleteOrderAPI,
} from '@/apis/order'
import type { OmsOrderDetail } from '@/types/order'
import JoyIcon from '@/components/JoyIcon.vue'

// state 是旧入口使用的下标，新增待发货时保留已有链接。
const navList = [
  { state: 0, status: -1, text: '全部' },
  { state: 1, status: 0, text: '待付款' },
  { state: 5, status: 1, text: '待发货' },
  { state: 2, status: 2, text: '待收货' },
  { state: 3, status: 3, text: '已完成' },
  { state: 4, status: 4, text: '已关闭' },
]
const tabCurrentIndex = ref(0)
const orderList = ref<OmsOrderDetail[]>([])
const loadingType = ref<'more' | 'loading' | 'noMore'>('more')
const failed = ref(false)
let requestId = 0
let page = 0
const shop = () => uni.switchTab({ url: '/pages/index/index' })

const loadData = async (type: 'add' | 'refresh' = 'refresh') => {
  if (type === 'add' && loadingType.value !== 'more') return
  const id = ++requestId
  const pageNum = type === 'add' ? page + 1 : 1
  loadingType.value = 'loading'
  failed.value = false
  try {
    const { data } = await getOrderListAPI({
      status: navList[tabCurrentIndex.value].status,
      pageNum,
      pageSize: 5,
    })
    if (id !== requestId) return
    page = pageNum
    orderList.value = page === 1 ? data.list : [...orderList.value, ...data.list]
    loadingType.value = page >= data.totalPage || data.list.length < 5 ? 'noMore' : 'more'
  } catch {
    if (id !== requestId) return
    failed.value = true
    loadingType.value = 'more'
  } finally {
    if (type === 'refresh') uni.stopPullDownRefresh()
  }
}

onLoad((options) => {
  tabCurrentIndex.value = Math.max(
    0,
    navList.findIndex((tab) => tab.state === Number(options?.state)),
  )
})
onShow(() => loadData())
onPullDownRefresh(() => loadData())

const changeTab = (index: number) => {
  if (tabCurrentIndex.value === index) return
  tabCurrentIndex.value = index
  orderList.value = []
  page = 0
  loadData()
}
const handleSwiperChange = (event: { detail: { current: number } }) =>
  changeTab(event.detail.current)

// 删除订单
const handleDeleteOrder = (orderId: number) => {
  uni.showModal({
    title: '提示',
    content: '是否要删除该订单？',
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '请稍后' })
        try {
          await deleteOrderAPI(orderId)
          uni.hideLoading()
          loadData()
        } catch (e) {
          uni.hideLoading()
          console.error('删除订单失败', e)
        }
      }
    },
  })
}

// 取消订单
const handleCancelOrder = (orderId: number) => {
  uni.showModal({
    title: '提示',
    content: '是否要取消该订单？',
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '请稍后' })
        try {
          await cancelUserOrderAPI(orderId)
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
const handlePayOrder = (orderId: number) => {
  uni.redirectTo({
    url: `/pages/money/pay?orderId=${orderId}`,
  })
}

// 确认收货
const handleReceiveOrder = (orderId: number) => {
  uni.showModal({
    title: '提示',
    content: '是否要确认收货？',
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '请稍后' })
        try {
          await confirmReceiveOrderAPI(orderId)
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

// 查看订单详情
const handleShowOrderDetail = (orderId: number) => {
  uni.navigateTo({
    url: `/pages/order/orderDetail?orderId=${orderId}`,
  })
}

// ===== 其他方法 =====

// 格式化订单状态
const formatStatus = (status: number): string => {
  const statusMap: Record<number, string> = {
    0: '等待付款',
    1: '等待发货',
    2: '等待收货',
    3: '交易完成',
    4: '交易关闭',
  }
  return statusMap[status] || ''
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

// 计算商品总数量
const calcTotalQuantity = (order: OmsOrderDetail): number => {
  let totalQuantity = 0
  if (order.orderItemList != null && order.orderItemList.length > 0) {
    for (const item of order.orderItemList) {
      totalQuantity += item.productQuantity
    }
  }
  return totalQuantity
}
</script>

<style scoped lang="scss">
.content {
  display: flex;
  flex-direction: column;
  height: calc(100vh - var(--window-top, 0px) - var(--window-bottom, 0px));
  background: #f5f6f8;
  color: #181a27;
}
.section-title {
  display: none;
}
button {
  margin: 0;
  background: none;
  color: inherit;
  padding: 0;
  line-height: 1.4;
  font-size: 13px;
  cursor: pointer;
}
.navbar {
  display: flex;
  padding: 8px;
  background: white;
  gap: 2px;
}
.nav-item {
  flex: 1;
  height: 36px;
  color: #727686;
  border-radius: 30px;
  white-space: nowrap;
  font-size: clamp(12px, 3.35vw, 14px);
}
.current {
  background: #181a27;
  color: white;
  font-weight: 600;
}
.swiper-box {
  height: 0;
  flex: 1;
  width: 100%;
}
.list-scroll-content {
  height: 100%;
  width: 100%;
}
.empty {
  display: grid;
  justify-items: center;
  gap: 18px;
  margin: 12vh auto 0;
  font-size: 17px;
  font-weight: 650;
}
.empty-icon {
  display: grid;
  place-items: center;
  background: #fff0f4;
  border-radius: 50%;
  width: 82px;
  height: 82px;
}
.order-item {
  background: white;
  border-radius: 18px;
  margin: 14px 16px;
  padding: 17px;
  font-size: 13px;
}
.i-top,
.goods-box-single,
.price-line,
.price-box,
.action-box {
  display: flex;
  align-items: center;
  gap: 10px;
}
.time,
.attr-box,
.price-box,
.price-line {
  color: #727686;
}
.state {
  margin-left: auto;
  font-weight: 600;
  color: #dc2851;
}
.delete {
  display: flex;
  padding: 4px;
}
.goods-box-single {
  margin-top: 16px;
  gap: 14px;
  cursor: pointer;
}
.goods-img {
  width: 88px;
  height: 88px;
  background: #f5f6f8;
  border-radius: 12px;
  flex: none;
}
.right {
  min-width: 0;
  flex: 1;
}
.title {
  font-size: 15px;
  font-weight: 600;
}
.attr-box {
  font-size: 12px;
  margin: 6px 0;
}
.price-line {
  justify-content: space-between;
}
.price-line text,
.price {
  color: #181a27;
  font-weight: 700;
  font-size: 16px;
}
.price-box,
.action-box {
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
}
.price-box {
  margin: 16px 0;
  padding-top: 14px;
  border-top: 1px solid #efeff3;
}
.price {
  font-size: 19px;
}
.action-btn {
  border: 1px solid #e1e2e7;
  border-radius: 24px;
  padding: 9px 13px;
}
.recom {
  border-color: #f63461;
  background: #f63461;
  color: white;
  font-weight: 600;
}
.empty .action-btn {
  padding: 12px 28px;
  font-size: 15px;
}
.load {
  margin: 16px auto 28px;
  color: #727686;
}
@media (min-width: 900px) {
  .content {
    height: calc(100vh - var(--joy-top, 76px));
    padding: 0 32px;
  }
  .section-title,
  .navbar,
  .order-item {
    width: 100%;
    max-width: 960px;
    margin: 0 auto;
  }
  .section-title {
    display: block;
    font-size: 29px;
    font-weight: 750;
    padding: 30px 0 22px;
  }
  .navbar {
    border-radius: 18px;
    padding: 11px;
    gap: 8px;
  }
  .nav-item {
    height: 39px;
    font-size: 15px;
  }
  .order-item {
    margin: 18px auto;
    padding: 24px 30px;
    font-size: 14px;
  }
  .goods-img {
    width: 102px;
    height: 102px;
  }
  .title,
  .price-line text {
    font-size: 17px;
  }
  .attr-box,
  .action-btn {
    font-size: 14px;
  }
  .action-btn {
    padding-inline: 20px;
  }
}
</style>
