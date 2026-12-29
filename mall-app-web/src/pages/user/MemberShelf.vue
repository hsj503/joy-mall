<template>
  <view class="shelf">
    <view class="inner">
      <view class="heading">
        <text>{{ meta.title }}</text>
        <button v-if="items.length" @click="clear" class="clear">清空</button>
      </view>
      <view v-if="!items.length" class="empty">
        <view class="badge"><JoyIcon :name="meta.icon" color="#f63461" :size="36" /></view>
        <text>{{ loading ? '正在加载' : failed ? '加载失败' : meta.empty }}</text>
        <button v-if="failed" @click="load(true)">重新加载</button>
        <button v-else-if="!loading" @click="shop">去逛逛</button>
      </view>
      <view class="grid">
        <view v-for="item in items" :key="item.id" class="tile" @click="open(item)">
          <image class="preview" :src="item.pic" mode="aspectFit" />
          <view class="copy">
            <text class="name ellipsis">{{ item.name }}</text>
            <text v-if="item.detail" class="detail clamp">{{ item.detail }}</text>
            <text v-if="item.price" class="price">¥{{ item.price }}</text>
            <text v-if="item.time" class="date">{{ item.time }}</text>
          </view>
          <JoyIcon name="chevron-right" color="#8b8d9b" :size="17" />
        </view>
      </view>
      <button v-if="items.length && !done" class="more" @click="load()">
        {{ loading ? '加载中…' : failed ? '重新加载' : '加载更多' }}
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { fetchBrandAttentionListAPI, clearBrandAttentionAPI } from '@/apis/memberBrandAttention'
import {
  fetchProductCollectionListAPI,
  clearProductCollectionAPI,
} from '@/apis/memberProductCollection'
import { fetchReadHistoryListAPI, clearReadHistoryAPI } from '@/apis/memberReadHistory'
import { formatDate } from '@/utils/date'

const props = defineProps<{ kind: 'brandAttention' | 'productCollection' | 'readHistory' }>()
const meta = {
  brandAttention: {
    title: '我的关注',
    empty: '还没有关注的品牌',
    icon: 'star',
    clear: clearBrandAttentionAPI,
  },
  productCollection: {
    title: '我的收藏',
    empty: '还没有收藏的商品',
    icon: 'heart',
    clear: clearProductCollectionAPI,
  },
  readHistory: {
    title: '我的足迹',
    empty: '还没有浏览记录',
    icon: 'clock',
    clear: clearReadHistoryAPI,
  },
}[props.kind]
type Entry = {
  id?: string
  target?: number
  pic?: string
  name?: string
  price?: string
  detail?: string
  time?: string
}
const items = ref<Entry[]>([])
const loading = ref(false)
const done = ref(false)
const failed = ref(false)
let page = 0
let requestId = 0
const shop = () => uni.switchTab({ url: '/pages/index/index' })
const open = (entry: Entry) => {
  const path = props.kind === 'brandAttention' ? 'brand/brandDetail' : 'product/product'
  if (entry.target) uni.navigateTo({ url: '/pages/' + path + '?id=' + entry.target })
}

async function load(refresh = false) {
  if (!refresh && (loading.value || done.value)) return
  const id = ++requestId
  const params = { pageNum: refresh ? 1 : page + 1, pageSize: 10 }
  loading.value = true
  failed.value = false
  try {
    const fetchList = {
      brandAttention: fetchBrandAttentionListAPI,
      productCollection: fetchProductCollectionListAPI,
      readHistory: fetchReadHistoryListAPI,
    }[props.kind]
    const { data } = await fetchList(params)
    if (id !== requestId) return
    const entries: Entry[] = data.list.map((item) =>
      'productId' in item
        ? {
            id: item.id,
            target: item.productId,
            pic: item.productPic,
            name: item.productName,
            price: item.productPrice,
            detail: item.productSubTitle,
            time:
              props.kind === 'readHistory' && item.createTime
                ? formatDate(new Date(item.createTime), 'yyyy-MM-dd hh:mm')
                : '',
          }
        : {
            id: item.id,
            target: item.brandId,
            pic: item.brandLogo,
            name: item.brandName,
            detail: item.brandCity,
          },
    )
    page = params.pageNum
    items.value = refresh ? entries : items.value.concat(entries)
    done.value = page >= data.totalPage || entries.length < params.pageSize
  } catch {
    if (id === requestId) failed.value = true
  } finally {
    if (id === requestId) loading.value = false
    if (refresh) uni.stopPullDownRefresh()
  }
}

function clear() {
  if (!items.value.length) return
  uni.showModal({
    title: '清空' + meta.title + '？',
    content: '清空后无法恢复。',
    confirmText: '清空',
    confirmColor: '#f63461',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await meta.clear()
        await load(true)
      } catch {
        uni.showToast({ title: '清空失败，请重试', icon: 'none' })
      }
    },
  })
}
onMounted(() => load())
defineExpose({ load, clear })
</script>

<style scoped lang="scss">
.shelf {
  min-height: calc(100vh - var(--joy-top, 0px) - var(--window-top, 0px));
  background: #f5f6f8;
  color: #181a27;
}
.inner {
  padding: 16px;
  max-width: 1064px;
  margin: auto;
}
.heading {
  display: none;
}
button {
  background: none;
  padding: 0;
  font-size: 14px;
  margin: 0;
  cursor: pointer;
}
.empty {
  padding: 14vh 0;
  display: grid;
  justify-items: center;
  gap: 18px;
  font-size: 17px;
  font-weight: 650;
}
.badge {
  height: 86px;
  width: 86px;
  background: #fff0f4;
  border-radius: 50%;
  display: grid;
  place-items: center;
}
.empty button {
  background: #f63461;
  border-radius: 30px;
  padding: 0 26px;
  color: white;
  line-height: 42px;
}
.grid {
  display: grid;
  gap: 14px;
}
.tile {
  display: flex;
  align-items: center;
  gap: 13px;
  background: white;
  padding: 16px;
  cursor: pointer;
  border-radius: 18px;
}
.preview {
  width: 92px;
  height: 92px;
  flex: none;
  border-radius: 14px;
  background: #f5f6f8;
}
.copy {
  flex: 1;
  min-width: 0;
}
.name {
  font-size: 15px;
  font-weight: 600;
}
.detail,
.date {
  display: block;
  font-size: 12px;
  color: #727686;
  margin-top: 5px;
}
.price {
  display: block;
  color: #e0244e;
  font-weight: 650;
  font-size: 17px;
  margin-top: 8px;
}
.more {
  color: #727686;
  margin: 16px auto;
}
@media (min-width: 900px) {
  .inner {
    padding: 32px;
  }
  .heading {
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 28px;
    font-weight: 750;
    margin-bottom: 22px;
  }
  .clear {
    color: #727686;
    padding: 0 16px;
    border-radius: 24px;
    background: white;
  }
  .grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 20px;
  }
  .tile {
    padding: 24px;
  }
  .preview {
    width: 112px;
    height: 112px;
  }
}
</style>
