<template>
  <view class="shop">
    <view class="mobile">
      <view class="head">
        <view class="brand"><image src="/static/joy/logo.svg" />JoyMall</view>
        <button aria-label="我的收藏" @click="favorite"><JoyIcon name="heart" :size="22" /></button>
        <button aria-label="消息通知" @click="go('notice/notice')"
          ><JoyIcon name="bell" :size="22"
        /></button>
      </view>
      <button class="search" @click="go('product/search')">
        <JoyIcon name="search" :size="18" color="#777d8c" />搜索手机、电脑、耳机
        <text>搜索</text>
      </button>
    </view>

    <view v-if="!home && status === 'loading'" class="skeleton" aria-label="正在加载商城"
      ><view /><view /><view
    /></view>
    <view v-else-if="!home" class="error">
      <JoyIcon name="refresh" :size="32" color="#f63461" />
      <text>暂时无法加载商城</text><button @click="reset">重新加载</button>
    </view>
    <template v-else>
      <view class="feature">
        <view class="campaign">
          <swiper
            v-if="slides.length"
            :current="current"
            class="slides"
            :circular="slides.length > 1"
            :duration="400"
            @change="current = $event.detail.current"
          >
            <swiper-item v-for="slide in slides" :key="slide.id">
              <view
                class="slide"
                role="link"
                tabindex="0"
                :aria-label="slide.name"
                @click="advertise(slide)"
                @keyup.enter="advertise(slide)"
              >
                <image class="campaign-image" :src="slide.image" mode="aspectFill" />
                <view v-if="slide.title" class="copy">
                  <text class="launch">新品上市</text>
                  <text class="model">{{ slide.title }}</text>
                  <text class="tagline">{{ slide.caption }}</text>
                  <view class="explore"
                    >立即选购<JoyIcon name="arrow-right" color="#fff" :size="16"
                  /></view>
                </view>
              </view>
            </swiper-item>
          </swiper>
          <button v-else class="default-slide" @click="go('product/newProductList')"
            >探索本期新品 <JoyIcon name="arrow-right"
          /></button>
          <view v-if="slides.length > 1" class="pagination">
            <button
              v-for="(_, i) in slides"
              :key="i"
              :aria-label="'第' + (i + 1) + '张推荐'"
              :class="{ active: current === i }"
              @click="current = i"
            />
          </view>
          <view v-if="slides.length > 1" class="arrows">
            <button aria-label="上一张" @click="rotate(-1)"
              ><JoyIcon name="back" :size="15"
            /></button>
            <button aria-label="下一张" @click="rotate(1)"
              ><JoyIcon name="chevron-right" :size="15"
            /></button>
          </view>
        </view>
        <view class="specials">
          <button class="feature-card float-button" @click="chat?.show()">
            <image src="/static/joy/assistant.webp" mode="aspectFit" />
            <view class="feature-copy">
              <text class="feature-title">AI 智能导购</text>
              <text class="subtitle">按预算和需求选好物</text>
              <view class="cta"
                >问问 AI <JoyIcon name="arrow-right" :size="15" color="#6643bc"
              /></view>
            </view>
          </button>
          <button class="feature-card flash" @click="go('seckill/index')">
            <image src="/static/joy/alarm.webp" mode="aspectFit" />
            <view class="feature-copy">
              <text class="feature-title">限时秒杀</text>
              <text class="subtitle">单场每人限购一件</text>
              <view class="cta"
                >进入会场 <JoyIcon name="arrow-right" :size="15" color="#c42c50"
              /></view>
            </view>
          </button>
        </view>
      </view>
      <view class="departments">
        <button
          v-for="entry in categories"
          :key="entry.id"
          class="dept"
          @click="go('product/list?sid=' + entry.id)"
        >
          <image :src="'/static/catalog/' + entry.pic + '.webp'" mode="aspectFit" />
          <text>{{ entry.title }}</text>
        </button>
        <button class="dept more" @click="openCategories"
          ><JoyIcon name="grid" :size="22" /><text>全部分类</text></button
        >
      </view>

      <view class="section-heading">
        <view class="tabs">
          <button
            v-for="(tab, idx) in selections"
            :key="tab.title"
            :class="{ selected: selected === idx }"
            @click="selected = idx"
          >
            {{ tab.title }}
          </button>
        </view>
        <button class="all" @click="go(selections[selected].route)"
          >查看全部 <JoyIcon name="chevron-right" :size="14" color="#666b7b"
        /></button>
      </view>
      <view class="products">
        <JoyProduct
          v-for="product in selections[selected].items"
          :key="product.id"
          :item="product"
        />
      </view>
      <view v-if="!selections[selected].items.length" class="notice">暂无可展示的商品</view>

      <template v-if="home.homeFlashPromotion?.productList?.length">
        <view class="section-heading"
          ><text class="section-title">本场特惠</text><text class="all">{{ endTime }}</text></view
        >
        <view class="products">
          <JoyProduct
            v-for="product in home.homeFlashPromotion.productList"
            :key="product.id"
            :item="promotion(product)"
          />
        </view>
      </template>
      <template v-if="home.brandList?.length">
        <view class="section-heading">
          <text class="section-title">精选品牌</text>
          <button class="all" @click="go('brand/list')"
            >全部品牌 <JoyIcon name="chevron-right" :size="14" color="#666b7b"
          /></button>
        </view>
        <view class="brands">
          <button
            v-for="brand in home.brandList"
            :key="brand.id"
            @click="go('brand/brandDetail?id=' + brand.id)"
          >
            <view
              ><text class="brand-name">{{ brand.name }}</text
              ><text class="brand-link">浏览商品 <JoyIcon name="arrow-right" :size="17" /></text
            ></view>
            <image :src="brandPic(brand)" mode="aspectFit" />
          </button>
        </view>
      </template>
      <view class="section-heading"><text class="section-title">更多好物</text></view>
      <view class="products"><JoyProduct v-for="p in items" :key="p.id" :item="p" /></view>
      <view class="notice">
        <text v-if="status === 'loading'">正在加载…</text
        ><text v-else-if="status === 'done'">已展示全部商品</text>
        <button v-else @click="load">{{
          status === 'error' ? '加载失败，点击重试' : '加载更多'
        }}</button>
      </view>
      <AiChatFloat ref="chat" />
    </template>
  </view>
</template>
<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getHomeContentAPI, getRecommendProductListAPI } from '@/apis/home'
import { storefrontGroups } from '@/utils/catalog'
import { getCategoryTreeAPI } from '@/apis/product'
import AiChatFloat from '@/components/AiChatFloat.vue'
import JoyProduct from '@/components/JoyProduct.vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useMemberStore } from '@/stores/member'
import { useJoyFeed } from '@/composables/useJoyFeed'
import type { PmsBrand } from '@/types/brand'
import type { PmsProduct } from '@/types/product'
import type { HomeContentResult, SmsHomeAdvertise } from '@/types/home'

const shortcuts = [
  { id: 19, title: '手机', pic: 26 },
  { id: 54, title: '笔记本', pic: 7 },
  { id: 53, title: '平板', pic: 11 },
  { id: 32, title: '影音', pic: 43 },
  { id: 34, title: '穿戴', pic: 32 },
  { id: 33, title: '配件', pic: 2 },
  { id: 56, title: '台式机', pic: 33 },
]
const visible = ref(new Set<number>())
const categories = computed(() => shortcuts.filter((entry) => visible.value.has(entry.id)))
async function loadCategories() {
  try {
    const { data } = await getCategoryTreeAPI()
    visible.value = new Set(
      storefrontGroups(data).flatMap((group) => group.children.map((item) => item.id)),
    )
  } catch {
    // 分类加载失败时仍保留「全部分类」入口。
  }
}
const member = useMemberStore()
const chat = ref<InstanceType<typeof AiChatFloat>>()
const home = ref<HomeContentResult>()
const current = ref(0)
const selected = ref(0)
const slides = computed(() =>
  (home.value?.advertiseList || []).map((item) => {
    const main = item.pic === '/static/catalog/hero-37.webp'
    return {
      ...item,
      image: main ? '/static/joy/pink.webp' : item.pic,
      title: main ? 'iPhone 17e' : '',
      caption: main ? 'A19 芯片  ·  4800 万像素主摄' : '',
    }
  }),
)
const selections = computed(() => [
  { title: '新品上架', items: home.value?.newProductList || [], route: 'product/newProductList' },
  { title: '人气推荐', items: home.value?.hotProductList || [], route: 'product/hotProductList' },
])
const endTime = computed(() => {
  const time = home.value?.homeFlashPromotion?.endTime?.match(/\d\d:\d\d/)?.[0]
  return time ? time + ' 结束' : ''
})
const promotion = (p: PmsProduct & { flashPromotionPrice?: number }) => ({
  ...p,
  price: p.flashPromotionPrice ?? p.price,
})
const brandPic = (brand: PmsBrand) =>
  home.value?.newProductList?.find((p) => p.brandId === brand.id)?.pic || brand.logo
const go = (route: string) => uni.navigateTo({ url: '/pages/' + route })
const favorite = () => go(member.hasLogin ? 'user/productCollection' : 'public/login')
const openCategories = () => uni.switchTab({ url: '/pages/category/category' })
function advertise(item: SmsHomeAdvertise) {
  if (/^\/pages\/(product\/product|brand\/brandDetail)\?id=\d+$/.test(item.url))
    uni.navigateTo({ url: item.url })
}
function rotate(delta: number) {
  current.value = (current.value + slides.value.length + delta) % slides.value.length
}
let requestId = 0
const { items, status, load, reset } = useJoyFeed<PmsProduct>(async (page) => {
  if (page.pageNum === 1) {
    void loadCategories()
    const token = ++requestId
    const { data } = await getHomeContentAPI()
    if (token !== requestId) return { list: [] }
    home.value = data
    current.value = 0
  }
  return { list: (await getRecommendProductListAPI(page)).data || [] }
})
onLoad(() => {
  void reset()
})
</script>

<style scoped lang="scss">
.shop {
  margin: 0 auto;
  max-width: 1200px;
  width: calc(100% - 32px);
  padding: calc(12px + var(--status-bar-height, 0px)) 0 30px;
}
button {
  background: transparent;
  line-height: 1.4;
  color: inherit;
  font-size: inherit;
  padding: 0;
  margin: 0;
  cursor: pointer;
  border-radius: 0;
}
.head,
.head button,
.brand,
.search,
.cta,
.explore,
.section-heading,
.tabs,
.all,
.dept,
.brands button,
.brand-link,
.arrows,
.pagination,
.arrows button {
  display: flex;
  align-items: center;
}
.head {
  height: 38px;
  gap: 15px;
}
.head button {
  height: 36px;
  justify-content: center;
  min-width: 28px;
}
.brand {
  margin-right: auto;
  gap: 8px;
  font: bold 25px/1 Arial, sans-serif;
  letter-spacing: -1.2px;
}
.brand image {
  width: 32px;
  height: 32px;
}
.search {
  gap: 8px;
  width: 100%;
  font-size: 14px;
  color: #747886;
  background: #fff;
  box-sizing: border-box;
  border-radius: 26px;
  padding: 5px 5px 5px 15px;
  margin: 12px 0 16px;
  box-shadow: 0 3px 14px #13183a05;
}
.search text {
  margin-left: auto;
  background: #181a27;
  color: white;
  font-size: 13px;
  padding: 7px 18px;
  border-radius: 20px;
}
.feature,
.specials,
.brands,
.products {
  display: grid;
  gap: 12px;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.feature {
  grid-template-columns: 100%;
}
.campaign {
  position: relative;
  border-radius: 20px;
  overflow: hidden;
  background: #f7e5f2;
  aspect-ratio: 2.1;
}
.slides,
.slide,
.campaign-image {
  width: 100%;
  height: 100%;
}
.slide {
  position: relative;
  cursor: pointer;
}
.copy {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  justify-content: center;
  padding-left: 6.5%;
  padding-bottom: 3%;
}
.launch {
  font-size: 11px;
  font-weight: 650;
  color: #ac244e;
  letter-spacing: 2px;
}
.model {
  font-size: clamp(25px, 7.1vw, 54px);
  line-height: 1.18;
  font-weight: 700;
  letter-spacing: -0.045em;
  margin: 4px 0;
}
.tagline {
  font-size: clamp(10px, 2.65vw, 18px);
  color: #544155;
}
.explore {
  justify-content: center;
  gap: 6px;
  border-radius: 24px;
  background: #1b1725;
  color: white;
  padding: 0 14px;
  height: 31px;
  font-weight: 500;
  margin-top: 13px;
  font-size: 12px;
}
.default-slide {
  height: 100%;
  width: 100%;
}
.pagination {
  position: absolute;
  bottom: 4px;
  left: 6.5%;
  gap: 5px;
}
.pagination button {
  height: 20px;
  display: flex;
  align-items: center;
}
.pagination button::before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 3px;
  background: #3924423b;
  transition: width 0.24s;
}
.pagination .active::before {
  width: 17px;
  background: #231a2b;
}
.arrows {
  display: none;
  position: absolute;
  right: 18px;
  bottom: 17px;
  gap: 8px;
}
.arrows button {
  height: 32px;
  width: 32px;
  border-radius: 50%;
  background: #ffffffbb;
  justify-content: center;
}
.feature-card {
  border-radius: 18px;
  display: flex;
  align-items: center;
  position: relative;
  background: linear-gradient(115deg, #ece7ff, #e3e6ff);
  text-align: left;
  padding: 16px 12px;
  min-height: 90px;
}
.feature-card.flash {
  background: linear-gradient(115deg, #ffe3e4, #ffece4);
}
.feature-card > image {
  position: absolute;
  right: 0;
  top: 8%;
  width: 45%;
  height: 84%;
  mix-blend-mode: multiply;
  transition: transform 0.3s;
}
.feature-copy {
  position: relative;
}
.feature-title,
.subtitle,
.brand-name {
  display: block;
}
.feature-title {
  font-size: clamp(14px, 3.85vw, 24px);
  font-weight: 700;
  letter-spacing: -0.4px;
}
.subtitle {
  display: none;
  color: #716987;
}
.cta {
  gap: 4px;
  font-size: 12px;
  color: #6643bc;
  margin-top: 8px;
}
.flash .cta {
  color: #bc284b;
}
.departments {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: white;
  overflow-x: auto;
  margin-top: 14px;
  border-radius: 18px;
  scrollbar-width: none;
}
.departments::-webkit-scrollbar {
  display: none;
}
.dept {
  flex: none;
  min-width: 19.2%;
  font-size: 12px;
  gap: 5px;
  flex-direction: column;
  padding: 12px 4px;
}
.dept > image {
  width: 44px;
  height: 44px;
}
.more {
  justify-content: center;
  height: 90px;
  gap: 12px;
  padding-top: 27px;
}
.section-heading {
  margin: 25px 0 14px;
  justify-content: space-between;
  gap: 10px;
}
.section-title,
.tabs .selected {
  color: #181a27;
  font-weight: 700;
  font-size: 20px;
  letter-spacing: -0.4px;
}
.tabs {
  gap: 20px;
  color: #777c8c;
  font-size: 15px;
}
.tabs button {
  overflow: visible;
}
.tabs .selected::before {
  content: '';
  position: absolute;
  bottom: -5px;
  height: 3px;
  background: #f63461;
  width: 23px;
  border-radius: 2px;
  left: calc(50% - 11px);
}
.all {
  font-size: 13px;
  color: #666b7b;
  gap: 3px;
  padding: 6px 0;
}
.brands button {
  background: linear-gradient(120deg, #e9ebf7, #fff);
  border-radius: 18px;
  justify-content: space-between;
  min-height: 112px;
  padding: 0 10px 0 16px;
  text-align: left;
}
.brands button:nth-child(even) {
  background: linear-gradient(120deg, #f6e6ee, #fffbfd);
}
.brands image {
  width: 48%;
  height: 88px;
  mix-blend-mode: multiply;
}
.brand-name {
  font-weight: 700;
  font-size: 18px;
}
.brand-link {
  gap: 4px;
  font-size: 12px;
  margin-top: 8px;
}
.error,
.notice {
  text-align: center;
  font-size: 14px;
  padding: 30px 0;
  color: #727686;
}
.error text {
  display: block;
  margin: 12px 0;
}
.notice button,
.error button {
  display: inline-block;
  border-radius: 28px;
  padding: 11px 24px;
  background: #fff;
  color: #343747;
}
.skeleton view {
  border-radius: 20px;
  background: #edeef2;
  height: 110px;
  margin-bottom: 16px;
}
.skeleton view:first-child {
  height: clamp(180px, 40vw, 360px);
}
@media (min-width: 620px) {
  .dept {
    min-width: 12%;
  }
  .products {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .feature-card {
    padding: 20px 22px;
  }
  .subtitle {
    display: block;
    font-size: 13px;
    margin-top: 4px;
  }
  .model {
    margin: 8px 0;
  }
  .explore {
    height: 42px;
    padding: 0 23px;
    font-size: 15px;
    gap: 12px;
    margin-top: 25px;
  }
  .pagination {
    bottom: 16px;
  }
  .arrows {
    display: flex;
  }
}
@media (min-width: 900px) {
  .shop {
    width: calc(100% - 64px);
    padding-top: 26px;
  }
  .mobile {
    display: none;
  }
  .feature {
    grid-template-columns: minmax(0, 2.08fr) minmax(0, 1fr);
    gap: 20px;
  }
  .campaign {
    aspect-ratio: 2.22;
    border-radius: 24px;
  }
  .specials {
    grid-template-columns: 100%;
    grid-template-rows: repeat(2, minmax(0, 1fr));
    gap: 18px;
  }
  .feature-card {
    border-radius: 23px;
    padding: 0 0 0 8%;
  }
  .feature-card > image {
    width: 44%;
    right: 2%;
    height: 90%;
    top: 5%;
  }
  .feature-title {
    font-size: clamp(21px, 2vw, 27px);
  }
  .subtitle {
    font-size: clamp(12px, 1.14vw, 15px);
    margin-top: 4px;
  }
  .cta {
    font-size: 14px;
    font-weight: 600;
    margin-top: clamp(10px, 1.6vw, 22px);
  }
  .model {
    font-size: clamp(42px, 4.4vw, 58px);
  }
  .launch {
    font-size: 15px;
  }
  .tagline {
    font-size: clamp(15px, 1.38vw, 18px);
  }
  .departments {
    margin-top: 21px;
    padding: 10px 14px;
    border-radius: 22px;
  }
  .dept {
    min-width: 0;
    flex: 1;
    font-size: 14px;
    font-weight: 550;
    flex-direction: row;
    gap: 6px;
    justify-content: center;
    padding: 9px 0;
  }
  .dept > image {
    width: clamp(40px, 4vw, 56px);
    height: clamp(40px, 4vw, 56px);
  }
  .dept.more {
    height: auto;
    border-left: 1px solid #e9eaf0;
  }
  .section-heading {
    margin: 33px 0 20px;
  }
  .section-title,
  .tabs .selected {
    font-size: 25px;
  }
  .tabs {
    gap: 27px;
    font-size: 18px;
  }
  .all {
    font-size: 15px;
  }
  .products {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 20px;
  }
  .brands {
    gap: 20px;
  }
  .brands button {
    padding: 18px 8%;
    min-height: 160px;
  }
  .brands image {
    height: 138px;
  }
  .brand-name {
    font-size: 25px;
  }
  .brand-link {
    font-size: 15px;
  }
}
@media (hover: hover) {
  .feature-card:hover > image,
  .dept:hover > image {
    transform: scale(1.07);
  }
  .all:hover,
  .dept:hover,
  .tabs button:hover {
    color: #f63461;
  }
  .arrows button:hover {
    background: #fff;
  }
}
</style>
