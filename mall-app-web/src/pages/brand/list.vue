<template>
  <view class="brand-page">
    <text class="title">精选品牌</text>
    <view class="brand-grid">
      <button v-for="item in items" :key="item.id" class="brand" @click="open(item.id)">
        <view class="copy">
          <text class="name">{{ item.name }}</text>
          <text class="count">{{ item.productCount }} 件商品</text>
          <view class="detail">探索品牌 <JoyIcon name="arrow-right" :size="15" /></view>
        </view>
        <view class="art">
          <image :src="cover[item.id] || item.logo" mode="aspectFit" />
        </view>
      </button>
    </view>
    <view class="foot">
      <text v-if="status === 'loading'">正在加载品牌…</text>
      <text v-else-if="status === 'done' && !items.length">暂无推荐品牌</text>
      <button v-else-if="status !== 'done'" @click="load">{{
        status === 'error' ? '加载失败，点击重试' : '加载更多'
      }}</button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import { getBrandRecommendListAPI } from '@/apis/brand'
import { useJoyFeed } from '@/composables/useJoyFeed'
import JoyIcon from '@/components/JoyIcon.vue'
import type { PmsBrand } from '@/types/brand'

const cover: Record<number, string> = {
  3: '/static/catalog/26.webp',
  51: '/static/catalog/39.webp',
}
const { items, status, load } = useJoyFeed<PmsBrand>(async (page) => ({
  list: (await getBrandRecommendListAPI(page)).data,
}))
const open = (id: number) => uni.navigateTo({ url: '/pages/brand/brandDetail?id=' + id })
onLoad(() => {
  void load()
})
</script>

<style lang="scss" scoped>
.brand-page {
  color: #181a27;
  padding: 16px;
  margin: auto;
  max-width: 1264px;
}
.title {
  display: block;
  font-size: 22px;
  font-weight: 700;
  margin: 4px 0 18px;
}
.brand-grid {
  display: grid;
  gap: 16px;
}
button {
  margin: 0;
  padding: 0;
  background: none;
  color: inherit;
  font-size: 14px;
  line-height: 1.4;
  cursor: pointer;
}
.brand {
  display: flex;
  width: 100%;
  background: linear-gradient(115deg, #ffe9dc, #ffe1db);
  border-radius: 22px;
  padding: 24px;
  text-align: left;
  align-items: center;
  overflow: hidden;
  &:nth-child(even) {
    background: linear-gradient(120deg, #e6ebff, #eee0fa);
  }
  &:hover image {
    transform: translateY(-4px) rotate(3deg);
  }
}
.copy {
  flex: 1;
}
.name {
  font-size: 26px;
  font-weight: 700;
}
.count {
  font-size: 14px;
  display: block;
  margin-top: 4px;
  color: #55586a;
}
.detail {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 20px;
  font-size: 13px;
  padding: 9px 14px;
  border-radius: 24px;
  background: #fff;
}
.art {
  width: 50%;
  height: 144px;
  mix-blend-mode: multiply;
  image {
    width: 100%;
    height: 100%;
    transition: transform 0.25s;
  }
}
.foot {
  padding: 24px;
  font-size: 13px;
  color: #727686;
  text-align: center;
}
@media (min-width: 780px) {
  .brand-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 22px;
  }
  .brand-page {
    padding: 32px;
  }
  .title {
    font-size: 30px;
    margin: 0 0 30px;
  }
  .name {
    font-size: 36px;
  }
  .brand {
    padding: 32px;
  }
  .art {
    height: 224px;
  }
}
</style>
