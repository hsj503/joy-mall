<template>
  <view class="brand-detail">
    <view v-if="brand" class="hero">
      <view class="intro">
        <text class="eyebrow">品牌专区</text>
        <text class="brand-name">{{ brand.name }}</text>
        <button
          class="follow"
          :class="{ active: favoriteStatus }"
          :disabled="busy"
          @click="toggleFavorite"
        >
          <JoyIcon
            :name="favoriteStatus ? 'check' : 'heart'"
            :size="16"
            :color="favoriteStatus ? '#d6204c' : '#fff'"
          />
          {{ favoriteStatus ? '已关注' : '关注品牌' }}
        </button>
      </view>
      <view class="art">
        <image :src="items[0]?.pic || brand.logo" mode="aspectFit" />
      </view>
    </view>
    <button v-if="unavailable" class="retry" @click="loadBrand">品牌信息加载失败，点击重试</button>
    <view v-if="story" class="story">
      <button class="story-toggle" @click="expanded = !expanded">
        品牌故事 <JoyIcon :class="{ expanded }" name="chevron-right" :size="18" />
      </button>
      <text class="story-text" :class="{ preview: !expanded }" @click="expanded = !expanded">{{
        story
      }}</text>
    </view>
    <view class="head">
      <text>品牌商品</text>
      <text v-if="total !== undefined" class="count">{{ total }} 件</text>
      <button @click="openFilters"><JoyIcon name="filter" :size="16" /> 筛选商品</button>
    </view>
    <view class="goods-list">
      <JoyProduct v-for="item in items" :key="item.id" :item="item" />
    </view>
    <view class="foot">
      <text v-if="status === 'loading'">正在加载…</text>
      <text v-else-if="status === 'done'">{{
        items.length ? '已展示全部商品' : '该品牌暂无商品'
      }}</text>
      <button v-else class="retry" @click="load">{{
        status === 'error' ? '加载失败，点击重试' : '加载更多'
      }}</button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { getBrandDetailAPI, getBrandProductListAPI } from '@/apis/brand'
import {
  createBrandAttentionAPI,
  deleteBrandAttentionAPI,
  getBrandAttentionDetailAPI,
} from '@/apis/memberBrandAttention'
import type { PmsBrand } from '@/types/brand'
import type { PmsProduct } from '@/types/product'
import { useMemberStore } from '@/stores/member'
import { useJoyFeed } from '@/composables/useJoyFeed'
import JoyIcon from '@/components/JoyIcon.vue'
import JoyProduct from '@/components/JoyProduct.vue'

const member = useMemberStore()
const brandId = ref(0)
const brand = ref<PmsBrand>()
const story = computed(() => {
  const text = brand.value?.brandStory?.trim() || ''
  // 原版样例库的华为条目误用了荣耀的介绍。运营更新后的内容照常展示。
  return brand.value?.name === '华为' && text.startsWith('荣耀品牌成立于2013年') ? '' : text
})
const expanded = ref(false)
const busy = ref(false)
const favoriteStatus = ref(false)
const unavailable = ref(false)
const { items, total, status, load } = useJoyFeed<PmsProduct>(
  async (page) => (await getBrandProductListAPI({ ...page, brandId: brandId.value })).data,
)

async function loadBrand() {
  unavailable.value = false
  try {
    brand.value = (await getBrandDetailAPI(brandId.value)).data
    unavailable.value = !brand.value
  } catch {
    unavailable.value = true
  }
}

async function readAttention() {
  if (!member.hasLogin || !brandId.value) {
    favoriteStatus.value = false
    return
  }
  if (busy.value) return
  busy.value = true
  try {
    const res = await getBrandAttentionDetailAPI(brandId.value)
    favoriteStatus.value = res.data != null
  } catch {
    favoriteStatus.value = false
  } finally {
    busy.value = false
  }
}

async function toggleFavorite() {
  const item = brand.value
  if (!item || busy.value) return
  if (!member.hasLogin) {
    uni.showModal({
      title: '登录后关注品牌',
      content: '登录后可以在「我的关注」中找到这个品牌。',
      confirmText: '去登录',
      confirmColor: '#f63461',
      success: (result) => {
        if (result.confirm) uni.navigateTo({ url: '/pages/public/login' })
      },
    })
    return
  }
  busy.value = true
  try {
    if (favoriteStatus.value) {
      await deleteBrandAttentionAPI(item.id)
    } else {
      await createBrandAttentionAPI({
        brandId: item.id,
        brandName: item.name,
        brandLogo: item.logo,
        brandCity: '',
      })
    }
    favoriteStatus.value = !favoriteStatus.value
    uni.showToast({ title: favoriteStatus.value ? '已关注品牌' : '已取消关注', icon: 'none' })
  } catch {
    uni.showToast({ title: '操作失败，请重试', icon: 'none' })
  } finally {
    busy.value = false
  }
}

function openFilters() {
  uni.navigateTo({ url: '/pages/product/list?brandId=' + brandId.value })
}

onLoad((options) => {
  brandId.value = Number(options?.id)
  void loadBrand()
  void load()
})
onShow(() => {
  void readAttention()
})
</script>

<style lang="scss" scoped>
.brand-detail {
  max-width: 1264px;
  margin: auto;
  padding: 16px;
  color: #181a27;
}
.hero,
button,
.head {
  display: flex;
  align-items: center;
}
.hero {
  background: linear-gradient(120deg, #edf0fc, #f8e4ef);
  border-radius: 22px;
  padding: 18px 24px;
  justify-content: space-between;
}
button {
  margin: 0;
  padding: 0;
  font-size: 14px;
  line-height: 1.5;
  background: none;
  color: inherit;
  cursor: pointer;
  gap: 6px;
  border-radius: 0;
}
.eyebrow {
  font-weight: 600;
  font-size: 12px;
  color: #5f6476;
  letter-spacing: 2px;
}
.brand-name {
  font-size: 30px;
  font-weight: 700;
  display: block;
  margin: 5px 0 18px;
}
.follow {
  padding: 10px 17px;
  background: #181a27;
  color: white;
  border-radius: 24px;
  font-size: 13px;
  &.active {
    background: #fff;
    color: #d6204c;
  }
}
.art {
  width: 48%;
  height: 140px;
  mix-blend-mode: multiply;
  image {
    width: 100%;
    height: 100%;
  }
}
.story {
  margin: 14px 0;
  background: #fff;
  padding: 16px 18px;
  border-radius: 18px;
}
.story-toggle {
  width: 100%;
  justify-content: space-between;
  font-size: 16px;
  font-weight: 650;
}
.expanded {
  transform: rotate(90deg);
}
.story-text {
  display: block;
  margin-top: 8px;
  color: #646979;
  font-size: 14px;
  line-height: 1.75;
  cursor: pointer;
  &.preview {
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }
}
.head {
  gap: 8px;
  margin: 24px 0 14px;
  font-size: 20px;
  font-weight: 700;
  button {
    margin-left: auto;
    padding: 5px 0;
    color: #55596b;
    font-size: 13px;
    font-weight: 500;
  }
}
.count {
  font-size: 13px;
  color: #727686;
  font-weight: 400;
}
.goods-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.foot {
  font-size: 13px;
  padding: 24px 0;
  text-align: center;
  color: #727686;
}
.retry {
  margin: 0 auto;
  background: #fff;
  border-radius: 24px;
  padding: 12px 24px;
}
@media (min-width: 640px) {
  .goods-list {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 16px;
  }
}
@media (min-width: 900px) {
  .brand-detail {
    padding: 32px;
  }
  .hero {
    padding: 24px 54px;
    border-radius: 28px;
  }
  .brand-name {
    font-size: 44px;
  }
  .art {
    height: 206px;
    width: 36%;
  }
  .head {
    font-size: 24px;
    margin: 28px 0 20px;
  }
  .story {
    padding: 20px 24px;
  }
  .goods-list {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 20px;
  }
}
</style>
