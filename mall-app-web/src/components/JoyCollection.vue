<template>
  <view class="collection">
    <view class="hero" :class="{ warm: mode === 'hot' }">
      <view class="copy">
        <text class="eyebrow">{{ mode === 'hot' ? 'JOY PICKS' : 'NEW ARRIVALS' }}</text>
        <text class="title">{{ mode === 'hot' ? '人气推荐' : '新品上架' }}</text>
        <button @click="openAll">浏览全部商品 <JoyIcon name="arrow-right" :size="15" /></button>
      </view>
      <view class="art">
        <image v-for="item in items.slice(0, 2)" :key="item.id" :src="item.pic" mode="aspectFit" />
      </view>
    </view>
    <view class="goods-list">
      <JoyProduct v-for="item in items" :key="item.id" :item="item" />
    </view>
    <view class="foot">
      <text v-if="status === 'loading'">正在加载…</text>
      <text v-else-if="status === 'done'">{{
        items.length ? '已展示全部商品' : '暂时没有商品'
      }}</text>
      <button v-else @click="emit('more')">{{
        status === 'error' ? '加载失败，点击重试' : '加载更多'
      }}</button>
    </view>
  </view>
</template>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import JoyProduct from '@/components/JoyProduct.vue'
import type { PmsProduct } from '@/types/product'

defineProps<{
  mode: 'new' | 'hot'
  items: PmsProduct[]
  status: 'loading' | 'more' | 'done' | 'error'
}>()
const emit = defineEmits<{ more: [] }>()
const openAll = () => uni.navigateTo({ url: '/pages/product/list' })
</script>

<style scoped lang="scss">
.collection {
  max-width: 1264px;
  margin: auto;
  padding: 16px;
  color: #181a27;
}
.hero {
  background: linear-gradient(112deg, #e2e5ff 15%, #e8def8 95%);
  border-radius: 22px;
  padding: 24px 20px;
  margin-bottom: 20px;
  position: relative;
  overflow: hidden;
  &.warm {
    background: linear-gradient(115deg, #ffe0db, #ffe9d4);
  }
}
.copy {
  position: relative;
  z-index: 1;
}
.eyebrow {
  font-size: 10px;
  letter-spacing: 2px;
  font-weight: 700;
}
.title {
  display: block;
  font-size: 26px;
  font-weight: 700;
  margin: 5px 0 16px;
}
button {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  margin: 0;
  padding: 0 14px;
  width: fit-content;
  border-radius: 24px;
  line-height: 36px;
  font-size: 13px;
  cursor: pointer;
  color: #181a27;
  background: #fff;
}
.art {
  position: absolute;
  width: 52%;
  inset: 0 0 0 auto;
  mix-blend-mode: multiply;
  image {
    position: absolute;
    width: 62%;
    height: 95%;
    left: 0;
    top: 18%;
    transform: rotate(-12deg);
    &:nth-child(2) {
      left: 39%;
      top: -8%;
      transform: rotate(12deg);
    }
  }
}
.goods-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.foot {
  font-size: 13px;
  padding: 26px 0;
  text-align: center;
  color: #727686;
  button {
    margin: auto;
  }
}
@media (min-width: 640px) {
  .goods-list {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 16px;
  }
}
@media (min-width: 900px) {
  .collection {
    padding: 32px;
  }
  .hero {
    padding: 40px 52px;
    margin-bottom: 32px;
    border-radius: 28px;
  }
  .eyebrow {
    font-size: 14px;
    letter-spacing: 3px;
  }
  .title {
    font-size: 44px;
    margin: 10px 0 24px;
  }
  .art {
    width: 50%;
    right: 3%;
  }
  .goods-list {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 20px;
  }
  button {
    font-size: 15px;
    line-height: 44px;
    padding: 0 20px;
  }
}
</style>
