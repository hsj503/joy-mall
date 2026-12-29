<template>
  <view class="content"
    ><view class="inner">
      <view class="heading">优惠券</view>
      <view class="navbar">
        <view
          v-for="(item, index) in navList"
          :key="index"
          class="nav-item"
          :class="{ current: tabCurrentIndex === index }"
          @click="handleTabClick(index)"
        >
          {{ item.text }}
        </view>
      </view>
      <view v-if="!couponList.length" class="empty">
        <JoyIcon name="coupon" :size="42" color="#f63461" />
        {{
          loading
            ? '正在加载'
            : failed
            ? '暂时无法获取优惠券'
            : '暂无' + navList[tabCurrentIndex].text + '的优惠券'
        }}
        <button v-if="failed" @click="loadData">重新加载</button>
      </view>
      <view
        v-for="(item, index) in couponList"
        :key="index"
        class="coupon-item"
        :class="{ used: useStatus !== 0 }"
      >
        <view class="con">
          <view class="left">
            <text class="title">{{ item.name }}</text>
            <text class="time">有效期至{{ formatDateTime(item.endTime) }}</text>
          </view>
          <view class="right">
            <text class="price">¥{{ item.amount }}</text>
            <text>满{{ item.minPoint }}可用</text>
          </view>

          <view class="circle l"></view>
          <view class="circle r"></view>
        </view>
        <text class="tips">{{ formatCouponUseType(item.useType) }}</text>
      </view>
    </view>
  </view></template
>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getMemberCouponListAPI } from '@/apis/coupon'
import type { SmsCoupon } from '@/types/coupon'
import { formatDate } from '@/utils/date'

// ===== 导航数据 =====
// Tab 导航列表
const navList = [
  { useStatus: 0, text: '未使用' },
  { useStatus: 1, text: '已使用' },
  { useStatus: 2, text: '已过期' },
]

// ===== 页面数据 =====
// 当前选中 Tab 索引
const tabCurrentIndex = ref(0)
// 优惠券使用状态
const useStatus = ref(0)
// 优惠券列表
const couponList = ref<SmsCoupon[]>([])

// ===== loadData =====
// 加载优惠券列表
const loading = ref(false)
const failed = ref(false)
let query = 0
const loadData = async () => {
  const current = ++query
  couponList.value = []
  loading.value = true
  failed.value = false
  try {
    const { data } = await getMemberCouponListAPI(useStatus.value)
    if (current === query) couponList.value = data
  } catch {
    if (current === query) failed.value = true
  } finally {
    if (current === query) loading.value = false
  }
}

// ===== onLoad =====
// 页面加载
onLoad(() => {
  loadData()
})

// ===== 事件处理方法 =====
// 切换 Tab
const handleTabClick = (index: number) => {
  tabCurrentIndex.value = index
  useStatus.value = navList[index].useStatus
  loadData()
}

// ===== 其他方法 =====
// 格式化日期时间
const formatDateTime = (time: string | null) => {
  if (time == null || time === '') {
    return '—'
  }
  const date = new Date(time)
  return formatDate(date, 'yyyy-MM-dd hh:mm:ss')
}

// 格式化优惠券使用类型
const formatCouponUseType = (useType: number) => {
  if (useType === 0) {
    return '全场通用'
  } else if (useType === 1) {
    return '指定分类商品可用'
  } else if (useType === 2) {
    return '指定商品可用'
  }
  return null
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
.navbar {
  display: flex;
  gap: 5px;
  padding: 7px;
  background: white;
  border-radius: 40px;
}
.nav-item {
  flex: 1;
  line-height: 40px;
  text-align: center;
  font-size: 14px;
  cursor: pointer;
  border-radius: 40px;
}
.current {
  background: #181a27;
  color: white;
}
.empty {
  display: grid;
  justify-items: center;
  gap: 18px;
  padding-top: 14vh;
  color: #727686;
}
.coupon-item {
  margin-top: 18px;
  padding: 20px;
  border-radius: 18px;
  background: linear-gradient(120deg, #fff0f4, white);
}
.con {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 14px;
}
.left {
  flex: 1;
}
.title {
  font-size: 17px;
  font-weight: 650;
}
.time,
.tips {
  display: block;
  font-size: 13px;
  color: #727686;
  margin-top: 10px;
}
.tips {
  padding-top: 14px;
  border-top: 1px dashed #d8d9e1;
}
.right {
  text-align: right;
  color: #df254f;
  font-size: 13px;
}
.price {
  display: block;
  font-size: 28px;
  font-weight: 700;
}
.used {
  filter: grayscale(1);
}
</style>
