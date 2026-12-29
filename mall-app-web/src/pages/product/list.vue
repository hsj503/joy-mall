<template>
  <view class="results">
    <view class="heading">
      <text class="title">{{ keyword ? '“' + keyword + '”' : categoryName || '全部商品' }}</text>
      <text v-if="total !== undefined" class="total">共 {{ total }} 件</text>
    </view>
    <view class="toolbar">
      <button class="search-input-wrap" @click="openSearch">
        <JoyIcon name="search" :size="18" color="#727686" />
        <text class="clamp">{{ keyword || '搜索商品名称或型号' }}</text>
      </button>
      <view class="sorting">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          :class="{ active: sort === tab.key }"
          @click="setSort(tab.key)"
        >
          {{ tab.label }}
        </button>
        <button :class="{ active: sort >= 3 }" @click="setSort(sort === 3 ? 4 : 3)">
          价格
          <text v-if="sort >= 3" class="direction">{{ sort === 3 ? '↑' : '↓' }}</text>
          <JoyIcon v-else name="sort" :size="14" color="#727686" />
        </button>
        <button class="filter" :class="{ active: category || brandId }" @click="drawer = true">
          <JoyIcon name="filter" :size="16" /> 筛选
        </button>
      </view>
    </view>

    <view class="body">
      <view class="filters" :class="{ open: drawer }" @click="drawer = false">
        <view class="panel" @click.stop>
          <view class="panel-heading">
            <text>筛选</text>
            <button v-if="brandId || category" class="reset" @click="clearFilters">重置</button>
            <button class="dismiss" aria-label="关闭筛选" @click="drawer = false">
              <JoyIcon name="close" :size="20" />
            </button>
          </view>
          <scroll-view scroll-y class="options">
            <view v-if="brands.length" class="group">
              <text class="group-title">品牌</text>
              <view class="chips">
                <button
                  v-for="brand in brands"
                  :key="brand.id"
                  :class="{ active: brandId === brand.id }"
                  @click="filter('brand', brand.id)"
                >
                  {{ brand.name }}
                </button>
              </view>
            </view>
            <button v-if="filterError" class="more" @click="loadFilters">重新加载筛选项</button>
            <view v-for="group in groups" :key="group.id" class="group">
              <text class="group-title">{{ group.name }}</text>
              <view class="chips">
                <button
                  v-for="child in group.children"
                  :key="child.id"
                  :class="{ active: category === child.id }"
                  @click="filter('category', child.id)"
                >
                  {{ child.name }}
                </button>
              </view>
            </view>
          </scroll-view>
        </view>
      </view>
      <view class="products">
        <view v-if="category || brandId" class="chosen">
          <button v-if="category" @click="filter('category', category)"
            >{{ categoryName || '当前分类' }} <JoyIcon name="close" :size="12"
          /></button>
          <button v-if="brandId" @click="filter('brand', brandId)"
            >{{ brandName || '当前品牌' }} <JoyIcon name="close" :size="12"
          /></button>
        </view>
        <view v-if="items.length" class="goods-list">
          <JoyProduct v-for="item in items" :key="item.id" :item="item" />
        </view>
        <view v-if="status === 'done' && !items.length" class="empty">
          <JoyIcon name="search" :size="36" color="#858997" />
          <text>没有找到匹配的商品</text>
          <button v-if="category || brandId" @click="clearFilters">清除筛选</button>
          <button v-else @click="openSearch">换个关键词</button>
        </view>
        <view v-else class="footer">
          <text v-if="status === 'loading'">正在加载商品…</text>
          <text v-else-if="status === 'done'">已展示全部商品</text>
          <button v-else class="more" @click="load">{{
            status === 'error' ? '加载失败，点击重试' : '加载更多'
          }}</button>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import JoyIcon from '@/components/JoyIcon.vue'
import JoyProduct from '@/components/JoyProduct.vue'
import { useJoyFeed } from '@/composables/useJoyFeed'
import { getCategoryTreeAPI, searchProductListAPI } from '@/apis/product'
import { getBrandRecommendListAPI } from '@/apis/brand'
import { storefrontGroups } from '@/utils/catalog'
import type { PmsProduct } from '@/types/product'
import type { PmsBrand } from '@/types/brand'

const keyword = ref('')
const category = ref<number>()
const brandId = ref<number>()
const drawer = ref(false)
const sort = ref(0)
const tabs = [
  { key: 0, label: '综合' },
  { key: 1, label: '新品' },
  { key: 2, label: '销量' },
]
const groups = ref<ReturnType<typeof storefrontGroups>>([])
const brands = ref<PmsBrand[]>([])
const filterError = ref(false)
const brandName = computed(() => brands.value.find((b) => b.id === brandId.value)?.name)
const categoryName = computed(
  () => groups.value.flatMap((g) => g.children || []).find((c) => c.id === category.value)?.name,
)

const { items, status, total, load, reset } = useJoyFeed<PmsProduct>(async (page) => {
  const params = {
    ...page,
    keyword: keyword.value || undefined,
    productCategoryId: category.value,
    brandId: brandId.value,
    sort: sort.value,
  }
  return (await searchProductListAPI(params)).data
})

async function loadFilters() {
  filterError.value = false
  const [tree, recommendations] = await Promise.allSettled([
    getCategoryTreeAPI(),
    getBrandRecommendListAPI({ pageNum: 1, pageSize: 20 }),
  ])
  if (tree.status === 'fulfilled') {
    groups.value = storefrontGroups(tree.value.data)
  } else filterError.value = true
  if (recommendations.status === 'fulfilled') brands.value = recommendations.value.data
  else filterError.value = true
}

function apply() {
  drawer.value = false
  uni.pageScrollTo({ scrollTop: 0, duration: 0 })
  void reset()
}

function setSort(key: number) {
  if (sort.value === key) return
  sort.value = key
  apply()
}

function filter(type: 'brand' | 'category', id: number) {
  const target = type === 'brand' ? brandId : category
  target.value = target.value === id ? undefined : id
  apply()
}

function clearFilters() {
  category.value = undefined
  brandId.value = undefined
  apply()
}

function openSearch() {
  uni.navigateTo({ url: '/pages/product/search?keyword=' + encodeURIComponent(keyword.value) })
}

onLoad((options) => {
  const term = options?.keyword || ''
  try {
    keyword.value = decodeURIComponent(term)
  } catch {
    keyword.value = term
  }
  category.value = Number(options?.sid) || undefined
  brandId.value = Number(options?.brandId) || undefined
  void loadFilters()
  void load()
})
</script>

<style scoped lang="scss">
.results {
  max-width: 1264px;
  margin: auto;
  padding: 16px;
  color: #181a27;
}
button {
  margin: 0;
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: inherit;
  font-size: 14px;
  gap: 5px;
  line-height: 1.4;
  background: transparent;
  border-radius: 0;
  cursor: pointer;
}
.heading,
.sorting,
.panel-heading,
.chips,
.chosen {
  display: flex;
  align-items: center;
}
.heading {
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}
.title {
  font-size: 21px;
  font-weight: 700;
  overflow-wrap: anywhere;
}
.total {
  flex-shrink: 0;
  font-size: 13px;
  color: #727686;
}
.toolbar {
  position: sticky;
  top: var(--window-top, 0px);
  z-index: 8;
  padding: 6px 0;
  margin-bottom: 10px;
  background: #f5f6f8;
}
.search-input-wrap {
  justify-content: flex-start;
  width: 100%;
  border-radius: 24px;
  height: 42px;
  gap: 9px;
  padding: 0 16px;
  color: #727686;
  border: 1px solid #eaebef;
  background: #fff;
}
.sorting {
  margin-top: 6px;
  justify-content: space-between;
  button {
    height: 40px;
    padding: 0 6px;
    color: #666b79;
  }
  .active {
    color: #d6204c;
    font-weight: 650;
  }
  .filter {
    border-left: 1px solid #dddee6;
    height: 22px;
    padding-left: 12px;
  }
}
.direction {
  font-weight: 700;
}
.filters {
  position: fixed;
  inset: 0;
  z-index: 200;
  background: rgba(24, 26, 39, 0.38);
  display: none;
  &.open {
    display: flex;
    align-items: flex-end;
  }
}
.panel {
  width: 100%;
  background: #fff;
  border-radius: 24px 24px 0 0;
  padding: 20px 18px calc(20px + env(safe-area-inset-bottom));
}
.panel-heading {
  gap: 14px;
  font-weight: 700;
  font-size: 20px;
  padding-bottom: 14px;
  border-bottom: 1px solid #ececf1;
  text {
    flex: 1;
  }
}
.reset {
  color: #d6204c;
  font-weight: 500;
}
.dismiss {
  width: 30px;
  height: 30px;
}
.options {
  height: 58vh;
  overscroll-behavior: contain;
}
.group {
  margin-top: 18px;
}
.group-title {
  display: block;
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 12px;
}
.chips,
.chosen {
  gap: 8px;
  flex-wrap: wrap;
  button {
    padding: 9px 13px;
    background: #f5f6f8;
    border-radius: 22px;
    font-size: 13px;
    &.active,
    &:hover {
      color: #d6204c;
      background: #fff0f4;
    }
  }
}
.chosen {
  margin-bottom: 14px;
  button {
    color: #b12247;
    background: #ffe7ee;
  }
}
.goods-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.empty {
  padding: 80px 0;
  font-size: 16px;
  display: flex;
  align-items: center;
  flex-direction: column;
  gap: 16px;
  button {
    color: white;
    border-radius: 26px;
    background: #181a27;
    padding: 12px 24px;
  }
}
.footer {
  padding: 28px 0;
  font-size: 13px;
  text-align: center;
  color: #727686;
}
.more {
  padding: 12px 24px;
  color: #181a27;
  background: #fff;
  border-radius: 24px;
  width: fit-content;
  margin: auto;
}
@media (min-width: 640px) {
  .goods-list {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 16px;
  }
}
@media (min-width: 900px) {
  .results {
    padding: 32px;
  }
  .heading {
    justify-content: flex-start;
  }
  .title {
    font-size: 30px;
  }
  .total {
    font-size: 15px;
  }
  .toolbar {
    top: var(--joy-top, 0px);
    margin: 0 0 18px;
  }
  .search-input-wrap,
  .sorting .filter,
  .dismiss {
    display: none;
  }
  .sorting {
    margin: 0;
    justify-content: flex-start;
    gap: 10px;
  }
  .sorting button {
    padding: 0 20px;
    border-radius: 24px;
    font-weight: 600;
  }
  .sorting .active {
    background: #181a27;
    color: #fff;
  }
  .body {
    display: grid;
    grid-template-columns: 232px minmax(0, 1fr);
    gap: 24px;
    align-items: start;
  }
  .filters,
  .filters.open {
    display: block;
    position: sticky;
    inset: auto;
    top: calc(var(--joy-top, 0px) + 68px);
    background: none;
    z-index: 1;
  }
  .panel {
    border-radius: 18px;
    padding: 20px;
  }
  .panel-heading {
    font-size: 17px;
  }
  .options {
    height: min(720px, calc(100vh - var(--joy-top, 0px) - 176px));
  }
  .goods-list {
    gap: 18px;
  }
}
@media (min-width: 1160px) {
  .goods-list {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
</style>
