<template>
  <view class="categories">
    <view class="head">
      <text class="page-title">商品分类</text>
      <button class="search" @click="open('/pages/product/search')">
        <JoyIcon name="search" :size="19" color="#727686" />
        搜索商品名称或型号
      </button>
    </view>

    <view v-if="loading" class="status">正在加载分类…</view>
    <button v-else-if="error" class="status" @click="loadData">加载失败，点击重试</button>
    <view v-else-if="groups.length" class="layout">
      <scroll-view scroll-x class="rail">
        <view class="tabs">
          <button class="tab" :class="{ active: !selected }" @click="selected = 0">精选分类</button>
          <button
            v-for="group in groups"
            :key="group.id"
            class="tab"
            :class="{ active: selected === group.id }"
            @click="selected = group.id"
            >{{ group.name }}</button
          >
        </view>
      </scroll-view>
      <view class="body">
        <view class="heading">
          <text>{{ current?.name || '精选分类' }}</text>
          <button class="all" @click="open('/pages/product/list')">
            全部商品 <JoyIcon name="chevron-right" :size="16" color="#727686" />
          </button>
        </view>
        <view class="tiles">
          <button
            v-for="item in visible"
            :key="item.id"
            class="tile"
            @click="open('/pages/product/list?sid=' + item.id)"
          >
            <view class="tile-image">
              <image
                v-if="pictures[item.id] || item.icon"
                :src="pictures[item.id] || item.icon"
                mode="aspectFit"
              />
              <JoyIcon v-else name="box" :size="40" color="#9296a3" />
            </view>
            <view class="tile-label">
              <view>
                <text>{{ item.name }}</text>
                <text v-if="item.productCount" class="count">{{ item.productCount }} 件商品</text>
              </view>
              <JoyIcon name="chevron-right" :size="17" color="#727686" />
            </view>
          </button>
        </view>
        <view class="quick">
          <button @click="open('/pages/brand/list')">
            <JoyIcon name="bag" :size="20" color="#b02a51" /> 精选品牌
            <JoyIcon name="arrow-right" :size="16" />
          </button>
          <button @click="open('/pages/product/newProductList')">
            <JoyIcon name="sparkle" :size="20" color="#715ab4" /> 新品上架
            <JoyIcon name="arrow-right" :size="16" />
          </button>
        </view>
      </view>
    </view>
    <view v-else class="status">暂无分类</view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getCategoryTreeAPI } from '@/apis/product'
import { storefrontGroups } from '@/utils/catalog'
import JoyIcon from '@/components/JoyIcon.vue'

const groups = ref<ReturnType<typeof storefrontGroups>>([])
const loading = ref(true)
const error = ref(false)
const selected = ref(0)
const pictures: Record<number, string> = {
  19: '/static/catalog/37.webp',
  32: '/static/catalog/44.webp',
  33: '/static/catalog/2.webp',
  34: '/static/catalog/32.webp',
  53: '/static/catalog/38.webp',
  54: '/static/catalog/39.webp',
  56: '/static/catalog/33.webp',
}

const current = computed(() => groups.value.find((group) => group.id === selected.value))
const visible = computed(
  () => current.value?.children ?? groups.value.flatMap((group) => group.children),
)

async function loadData() {
  loading.value = true
  error.value = false
  try {
    groups.value = storefrontGroups((await getCategoryTreeAPI()).data)
  } catch {
    error.value = true
  } finally {
    loading.value = false
  }
}

const open = (url: string) => uni.navigateTo({ url })
onLoad(loadData)
</script>

<style scoped lang="scss">
.categories {
  margin: 0 auto;
  max-width: 1264px;
  padding: 16px 16px 32px;
  color: #181a27;
}
button {
  border-radius: 0;
  cursor: pointer;
  color: inherit;
  background: transparent;
  margin: 0;
  padding: 0;
  font-size: 14px;
  line-height: 1.45;
}
.page-title {
  display: none;
}
.search,
.all,
.quick button,
.tile-label,
.heading {
  display: flex;
  align-items: center;
}
.search {
  color: #727686;
  text-align: left;
  height: 44px;
  gap: 10px;
  width: 100%;
  padding: 0 17px;
  background: #fff;
  border: 1px solid #e6e7ef;
  border-radius: 25px;
}
.status {
  text-align: center;
  width: 100%;
  padding: 54px 0;
  color: #727686;
  font-size: 14px;
}
.rail {
  margin: 18px 0 24px;
  white-space: nowrap;
  width: 100%;
}
.tabs {
  display: flex;
  gap: 6px;
}
.tab {
  color: #5d6171;
  padding: 9px 13px;
  flex-shrink: 0;
  border-radius: 24px;
  &.active {
    background: #181a27;
    color: #fff;
    font-weight: 600;
  }
}
.body {
  min-width: 0;
}
.heading {
  justify-content: space-between;
  font-weight: 700;
  font-size: 20px;
  margin-bottom: 14px;
}
.all {
  font-size: 13px;
  font-weight: 400;
  gap: 4px;
  color: #727686;
  padding: 7px 0;
}
.tiles,
.quick {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.tile {
  padding: 12px;
  background: #fff;
  border-radius: 18px;
  text-align: left;
  transition: box-shadow 0.2s;
  &:hover {
    box-shadow: 0 10px 24px rgba(27, 26, 44, 0.06);
  }
}
.tile-image {
  display: flex;
  align-items: center;
  justify-content: center;
  height: clamp(108px, 31vw, 172px);
  image {
    width: 100%;
    height: 100%;
  }
}
.tile-label {
  padding: 12px 4px 3px;
  justify-content: space-between;
  font-weight: 650;
  font-size: 16px;
}
.count {
  display: block;
  font-size: 12px;
  color: #727686;
  font-weight: 400;
  margin-top: 3px;
}
.quick {
  margin-top: 18px;
  button {
    font-weight: 600;
    border-radius: 18px;
    padding: 20px 8px;
    justify-content: center;
    gap: 8px;
    background: #ffe9ef;
    &:last-child {
      background: #eeeafc;
    }
  }
}
@media (min-width: 640px) {
  .tiles {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 18px;
  }
}
@media (min-width: 900px) {
  .categories {
    padding: 32px;
  }
  .page-title {
    display: block;
    font-size: 30px;
    font-weight: 700;
  }
  .head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 32px;
  }
  .search {
    display: none;
  }
  .layout {
    display: grid;
    grid-template-columns: 206px minmax(0, 1fr);
    gap: 32px;
    align-items: start;
  }
  .rail {
    position: sticky;
    top: calc(var(--joy-top, 0px) + 20px);
    height: auto;
    margin: 0;
    border-radius: 22px;
    background: #fff;
  }
  .tabs {
    padding: 14px;
    flex-direction: column;
  }
  .tab {
    text-align: left;
    padding: 14px 20px;
    font-size: 16px;
    &:hover:not(.active) {
      background: #f5f6f8;
    }
  }
  .tile {
    padding: 20px;
  }
  .tile-label {
    padding-top: 16px;
    font-size: 18px;
  }
  .count {
    font-size: 13px;
  }
  .quick {
    gap: 18px;
    button {
      padding: 26px;
      font-size: 16px;
    }
  }
}
</style>
