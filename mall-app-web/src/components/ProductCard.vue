<template>
  <view
    class="product-card"
    role="link"
    tabindex="0"
    @click="handleView"
    @keyup.enter.self="handleView"
  >
    <image class="thumb" :src="thumb" mode="aspectFit" />
    <view class="card-body">
      <text class="name ellipsis">{{ item.name || '商品 ' + item.skuId }}</text>
      <text class="source clamp">{{ sourceText }}{{ item.reason ? ' · ' + item.reason : '' }}</text>
      <view class="meta-row">
        <text class="price">{{ priceText }}</text>
        <button class="btn-cart" @click.stop="handleCart">选规格</button>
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
  return price === undefined || price === null
    ? '查看价格'
    : '¥' + Number(price).toLocaleString('zh-CN')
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
  align-items: center;
  gap: 12px;
  background: white;
  border: 1px solid #eeeef4;
  border-radius: 16px;
  padding: 12px;
}
.product-card:hover {
  border-color: #cdc4fb;
}
.thumb {
  width: 86px;
  height: 86px;
  border-radius: 12px;
  background: #f5f6f8;
  flex: none;
}
.card-body {
  flex: 1;
  min-width: 0;
}
.name {
  font-size: 14px;
  color: #181a27;
  font-weight: 650;
  line-height: 1.4;
}
.meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-top: 6px;
}
.source {
  font-size: 11px;
  color: #727686;
  margin-top: 3px;
}
.price {
  font-size: 17px;
  color: #f63461;
  font-weight: 700;
}
.btn-cart {
  margin: 0;
  background: #fff0f3;
  border-radius: 16px;
  color: #dc204e;
  padding: 0 14px;
  font-weight: 600;
  font-size: 12px;
  line-height: 30px;
}
.btn-cart:hover {
  background: #f63461;
  color: white;
}
@media (max-width: 359px) {
  .thumb {
    width: 68px;
    height: 68px;
  }
  .btn-cart {
    padding: 0 9px;
  }
  .price {
    font-size: 15px;
  }
}
</style>
