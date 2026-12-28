<template>
  <view class="product-card" @click="handleView">
    <image class="thumb" :src="thumb" mode="aspectFill" />
    <view class="card-body">
      <text class="name clamp">{{ item.name || ('商品 ' + item.skuId) }}</text>
      <view class="meta-row">
        <text class="price">¥{{ priceText }}</text>
        <text class="source" :class="'source-' + (item.source || 'es')">
          {{ sourceText }}
        </text>
      </view>
      <text class="reason clamp">{{ item.reason || 'AI 混合检索推荐' }}</text>
      <view class="card-actions">
        <button class="btn-detail" size="mini" @click.stop="handleView">查看详情</button>
        <button class="btn-cart" size="mini" @click.stop="handleCart">选规格</button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { aiFeedbackAPI } from '@/apis/ai'
import type { RecommendItem } from '@/apis/ai'

const props = defineProps<{
  item: RecommendItem
  keyword?: string
  requestId?: string
}>()

const thumb = computed(() => props.item.pic || '/static/errorImage.jpg')

const priceText = computed(() => {
  const price = props.item.price
  return price === undefined || price === null ? '—' : String(price)
})

const sourceText = computed(() => {
  switch (props.item.source) {
    case 'both':
      return '双路命中'
    case 'vector':
      return '语义召回'
    case 'fallback':
      return '默认推荐'
    default:
      return '关键词召回'
  }
})

const feedback = (action: 'view' | 'cart') => {
  aiFeedbackAPI({
    skuId: props.item.skuId,
    action,
    keyword: props.keyword,
    requestId: props.requestId,
  })
}

const handleView = () => {
  feedback('view')
  uni.navigateTo({ url: `/pages/product/product?id=${props.item.skuId}` })
}

const handleCart = () => {
  feedback('cart')
  uni.navigateTo({ url: `/pages/product/product?id=${props.item.skuId}&selectSpec=1` })
}
</script>

<style scoped>
.product-card {
  display: flex;
  background: #ffffff;
  border-radius: 16rpx;
  padding: 16rpx;
  margin: 12rpx 0;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.05);
}
.thumb {
  width: 150rpx;
  height: 150rpx;
  border-radius: 12rpx;
  background: #f2f3f5;
  flex-shrink: 0;
}
.card-body {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  padding-left: 16rpx;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.name {
  font-size: 28rpx;
  color: #303133;
  font-weight: 500;
}
.meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 6rpx 0;
}
.price {
  font-size: 32rpx;
  color: #fa436a;
  font-weight: bold;
}
.source {
  font-size: 20rpx;
  color: #909399;
  background: #f2f3f5;
  padding: 2rpx 10rpx;
  border-radius: 20rpx;
}
.source-both {
  color: #409eff;
  background: #ecf5ff;
}
.source-vector {
  color: #67c23a;
  background: #f0f9eb;
}
.reason {
  font-size: 22rpx;
  color: #909399;
}
.card-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12rpx;
  margin-top: 8rpx;
}
.btn-detail,
.btn-cart {
  font-size: 22rpx;
  line-height: 48rpx;
  height: 48rpx;
  padding: 0 20rpx;
  margin: 0;
  border-radius: 24rpx;
}
.btn-detail {
  background: #f2f3f5;
  color: #606266;
}
.btn-cart {
  background: #fa436a;
  color: #ffffff;
}
.clamp {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}
</style>
