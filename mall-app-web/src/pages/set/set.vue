<template>
  <view class="content"
    ><view class="inner">
      <view class="heading">账户设置</view>
      <view class="summary">
        <JoyIcon name="user" :size="24" color="#dc2851" />
        <text class="username clamp">{{ memberStore.memberInfo?.username || '尚未登录' }}</text>
        <button v-if="!memberStore.hasLogin" class="signin" @click="login">去登录</button>
      </view>
      <view class="links">
        <button v-for="item in links" :key="item.title" @click="navigate(item)">
          <JoyIcon :name="item.icon" :size="20" />{{ item.title }}
          <JoyIcon name="chevron-right" color="#9d9fac" :size="16" />
        </button>
      </view>
      <button v-if="memberStore.hasLogin" class="logout" @click="toLogout">
        <JoyIcon name="logout" color="#df254f" :size="19" />退出登录
      </button>
    </view></view
  >
</template>

<script setup lang="ts">
import { useMemberStore } from '@/stores/member'
import JoyIcon from '@/components/JoyIcon.vue'
const memberStore = useMemberStore()
const links = [
  { title: '收货地址', icon: 'location', url: '/pages/address/address', auth: true },
  { title: '消息通知', icon: 'bell', url: '/pages/notice/notice' },
  { title: '帮助中心', icon: 'message', url: '/pages/help/index' },
  { title: '关于 JoyMall', icon: 'bag', url: 'https://github.com/hsj503/joy-mall' },
]
const login = () => uni.navigateTo({ url: '/pages/public/login' })
function navigate(item: (typeof links)[number]) {
  if (item.auth && !memberStore.hasLogin) return login()
  if (item.url.startsWith('https:')) return navToOuter(item.url)
  uni.navigateTo({ url: item.url })
}
// 退出登录
const toLogout = () => {
  uni.showModal({
    content: '确定要退出登录么',
    success: (e) => {
      if (e.confirm) {
        memberStore.memberLogout()
        uni.showToast({
          title: '已退出登录',
          icon: 'success',
        })
        setTimeout(() => {
          uni.switchTab({ url: '/pages/user/user' })
        }, 200)
      }
    },
  })
}

// 外部链接导航
const navToOuter = (url: string) => {
  // #ifdef H5
  window.location.href = url
  // #endif
  // #ifdef APP-PLUS
  plus.runtime.openURL(url)
  // #endif
  // #ifdef MP
  uni.setClipboardData({
    data: url,
    success: () => {
      uni.showToast({
        title: '链接已复制到剪贴板',
        icon: 'none',
      })
    },
  })
  // #endif
}
</script>
<style scoped lang="scss">
.content {
  min-height: calc(100vh - var(--joy-top, 0px) - var(--window-top, 0px));
  background: #f5f6f8;
  padding: 16px;
  color: #181a27;
}
.inner {
  max-width: 720px;
  margin: auto;
}
.heading {
  display: none;
  font-size: 28px;
  font-weight: 750;
  margin-bottom: 22px;
}
button {
  margin: 0;
  background: none;
  padding: 0;
  color: inherit;
  line-height: 1.5;
  font-size: 14px;
  cursor: pointer;
}
@media (min-width: 900px) {
  .content {
    padding: 36px 32px;
  }
  .heading {
    display: block;
  }
}
.summary,
.links,
.logout {
  padding: 4px 20px;
  background: white;
  border-radius: 18px;
  margin-bottom: 16px;
}
.summary,
button {
  display: flex;
  align-items: center;
  gap: 14px;
  font-size: 15px;
}
.summary {
  padding: 24px 20px;
  background: linear-gradient(125deg, #ffe1ea, #ebe5ff);
}
.username {
  font-size: 18px;
  font-weight: 700;
}
.signin {
  margin-left: auto;
  color: #da204c;
}
.links button {
  width: 100%;
  height: 60px;
  justify-content: space-between;
}
.links button + button {
  border-top: 1px solid #f1f2f4;
}
.links button :last-child {
  margin-left: auto;
}
.logout {
  justify-content: center;
  color: #df254f;
  gap: 8px;
  height: 54px;
}
</style>
