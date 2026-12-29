<script setup lang="ts">
import { onLaunch, onShow, onHide } from '@dcloudio/uni-app'

onLaunch(() => {
  // 清除早期版本记住的登录口令，保留用户名及当前登录状态。
  uni.removeStorageSync('password')
  console.log('App Launch')
})
onShow(() => {
  console.log('App Show')
})
onHide(() => {
  console.log('App Hide')
})
</script>

<style lang="scss">
// 字体图标
@use '@/styles/fonts.scss';

page {
  background: #f5f6f8;
  color: #181a27;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Microsoft YaHei',
    Arial, sans-serif;
  -webkit-font-smoothing: antialiased;
}

/* #ifdef H5 */
uni-page-head .uni-page-head {
  box-shadow: none;
  border-bottom: 1px solid #f0f1f5;
}
uni-page-head .uni-page-head__title {
  color: #181a27;
  font-weight: 600;
}
uni-tabbar .uni-tabbar {
  box-shadow: 0 -1px 0 #1916270b, 0 -6px 24px #24103804;
}
uni-button::after {
  border: none !important;
}
uni-button:not([disabled]),
[role='button'],
[role='link'] {
  cursor: pointer;
}
uni-button:focus-visible,
[tabindex]:focus-visible {
  outline: 2px solid #fc6284;
  outline-offset: 2px;
}
@media (min-width: 900px) {
  :root {
    --joy-top: 76px;
  }
  uni-tabbar,
  uni-page-head {
    display: none !important;
  }
  uni-page,
  uni-page-wrapper,
  uni-page-body {
    --window-top: 0px !important;
    --window-bottom: 0px !important;
  }
  uni-page-wrapper {
    padding-top: 0 !important;
    padding-bottom: 0 !important;
  }
  uni-page-body {
    min-height: calc(100vh - var(--joy-top)) !important;
  }
}
@media (prefers-reduced-motion: reduce) {
  uni-view,
  uni-image,
  uni-button {
    transition-duration: 0.01ms !important;
    animation-duration: 0.01ms !important;
  }
}
/* #endif */

view,
navigator,
input,
scroll-view {
  box-sizing: border-box;
}

swiper,
scroll-view {
  flex: 1;
  height: 100%;
  overflow: hidden;
}

image {
  width: 100%;
  height: 100%;
  vertical-align: middle;
}

// 一行省略
.clamp {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

// 两行省略
.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  line-clamp: 2;
  -webkit-line-clamp: 2;
}

// 边框样式（底部边框）
.b-b:after,
.b-t:after {
  position: absolute;
  z-index: 3;
  left: 0;
  right: 0;
  height: 0;
  content: '';
  transform: scaleY(0.5);
  border-bottom: 1px solid #e4e7ed;
}

.b-b:after {
  bottom: 0;
}

.b-t:after {
  top: 0;
}
</style>
