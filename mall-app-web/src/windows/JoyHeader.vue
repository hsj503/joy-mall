<template>
  <view class="site-head">
    <view class="inner">
      <button class="wordmark" @click="go('index/index')">
        <image src="/static/joy/logo.svg" />JoyMall
      </button>
      <view class="nav">
        <button
          v-for="item in pages"
          :key="item.path"
          :class="{ current: route === item.path }"
          @click="go(item.path)"
          >{{ item.text }}</button
        >
      </view>
      <view class="searchbox">
        <JoyIcon name="search" color="#7e8292" :size="19" />
        <input
          v-model="term"
          placeholder="搜索商品、型号"
          confirm-type="search"
          @confirm="search"
        />
        <button aria-label="搜索" @click="search">{{ term.trim() ? '搜索' : '↵' }}</button>
      </view>
      <view class="tools">
        <button
          aria-label="我的购物车"
          title="购物车"
          :class="{ current: route === 'cart/cart' }"
          @click="go('cart/cart')"
        >
          <JoyIcon name="cart" :size="23" :color="route === 'cart/cart' ? '#f63461' : '#181a27'" />
        </button>
        <button class="profile" aria-label="个人中心" @click="go('user/user')">
          <JoyIcon name="user" :size="21" :color="route === 'user/user' ? '#f63461' : '#181a27'" />
          <text class="clamp">{{ member.memberInfo?.nickname || '我的' }}</text>
        </button>
      </view>
    </view>
  </view>
</template>
<script setup lang="ts">
import { computed, getCurrentInstance, ref, watch } from 'vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useMemberStore } from '@/stores/member'
import { useSearchStore } from '@/stores/search'

const member = useMemberStore()
const searchStore = useSearchStore()
const term = ref('')
const instance = getCurrentInstance()
const route = computed(() => {
  const page = (instance?.proxy as { $route?: { path: string; query?: { helpOnly?: string } } })
    ?.$route
  const path = page?.path.replace(/^\/(?:pages\/)?/, '') || 'index/index'
  // 两个入口共用页面路径。帮助模式下点击顶部的「AI 导购」仍需切回购物会话。
  return path === 'ai/assistant' && page?.query?.helpOnly === '1' ? path + '?helpOnly=1' : path
})
watch(route, () => {
  term.value = ''
})
const pages = [
  { path: 'index/index', text: '首页' },
  { path: 'category/category', text: '商品分类' },
  { path: 'product/newProductList', text: '新品' },
  { path: 'seckill/index', text: '限时秒杀' },
  { path: 'ai/assistant', text: 'AI 导购' },
]
function go(path: string) {
  if (route.value === path) return uni.pageScrollTo({ scrollTop: 0 })
  const url = '/pages/' + path
  if (['index/index', 'category/category', 'cart/cart', 'user/user'].includes(path))
    uni.switchTab({ url })
  else uni.navigateTo({ url })
}
function search() {
  const q = term.value.trim()
  if (q) {
    searchStore.addKeyword(q)
    uni.navigateTo({ url: '/pages/product/list?keyword=' + encodeURIComponent(q) })
    term.value = ''
  } else go('product/search')
}
</script>
<style lang="scss" scoped>
.site-head {
  height: 76px;
  background: white;
  border-bottom: 1px solid #eeeef2;
  color: #181a27;
}
.inner,
.wordmark,
.nav,
.searchbox,
.tools,
.profile {
  display: flex;
  align-items: center;
}
.inner {
  height: 100%;
  margin: auto;
  width: calc(100% - 64px);
  max-width: 1200px;
  gap: clamp(20px, 3.5vw, 56px);
}
button {
  border-radius: 0;
  cursor: pointer;
  padding: 0;
  margin: 0;
  color: inherit;
  background: none;
  line-height: normal;
  font-size: 15px;
  white-space: nowrap;
}
button:hover {
  color: #f63461;
}
.wordmark {
  font: bold 27px Arial, sans-serif;
  letter-spacing: -1.3px;
  gap: 9px;
}
.wordmark image {
  width: 36px;
  height: 36px;
}
.nav {
  height: 100%;
  gap: clamp(18px, 2.4vw, 36px);
}
.nav button {
  height: 100%;
  display: flex;
  align-items: center;
  font-weight: 500;
  position: relative;
}
.nav button.current {
  font-weight: 700;
}
.nav button.current::before {
  content: '';
  position: absolute;
  bottom: 12px;
  left: 25%;
  width: 50%;
  height: 3px;
  background: #f63461;
  border-radius: 4px;
}
.searchbox {
  margin-left: auto;
  background: #f4f5f8;
  gap: 10px;
  border: 1px solid transparent;
  height: 40px;
  border-radius: 20px;
  max-width: 266px;
  flex: 1;
  min-width: 116px;
  padding: 0 14px;
}
.searchbox:focus-within {
  border-color: #f993ad;
  background: #fff;
}
.searchbox input {
  flex: 1;
  min-width: 0;
  font-size: 14px;
}
.searchbox button {
  color: #626677;
  font-size: 13px;
}
.tools {
  gap: 22px;
}
.tools button {
  display: flex;
  align-items: center;
  padding: 6px 2px;
}
.profile {
  gap: 7px;
}
.profile text {
  max-width: 75px;
  font-size: 14px;
}
@media (max-width: 1040px) {
  .inner {
    gap: 20px;
  }
  .tools {
    gap: 14px;
  }
  .profile text {
    display: none;
  }
  .nav button {
    font-size: 14px;
  }
}
</style>
