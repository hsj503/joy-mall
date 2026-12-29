<template>
  <view class="content"
    ><view class="inner">
      <view class="heading">消息通知</view>
      <view class="news">
        <view class="badge"><JoyIcon name="bell" color="#ee2858" :size="24" /></view>
        <view
          ><text class="title">商城公告</text><text class="detail">从商品选购到查看订单</text></view
        >
      </view>
      <button v-for="item in notices" :key="item.url" @click="open(item.url)">
        <JoyIcon :name="item.icon" :size="23" color="#eb3058" />
        <view class="copy">
          <text class="title">{{ item.title }}</text>
          <text class="detail">{{ item.description }}</text>
        </view>
        <JoyIcon name="chevron-right" :size="16" color="#9194a1" />
      </button> </view
  ></view>
</template>
<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
const notices = [
  {
    title: '查看新上架商品',
    description: '手机、平板、电脑与音频配件已加入新品专区。',
    icon: 'bag',
    url: '/pages/product/newProductList',
  },
  {
    title: '试试智能导购',
    description: '输入型号、预算或用途，从推荐卡直接挑选规格。',
    icon: 'sparkle',
    url: '/pages/ai/assistant',
  },
  {
    title: '秒杀订单提醒',
    description: '每场活动限购一件。超时未付款将自动关单，关闭后无法再次参与本场。',
    icon: 'bolt',
    url: '/pages/seckill/index',
  },
]
const open = (url: string) => uni.navigateTo({ url })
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
.news,
button {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 22px 18px;
  text-align: left;
  border-radius: 18px;
  background: white;
  margin-bottom: 14px;
}
.news {
  background: linear-gradient(125deg, #ffe1ea, #ebe5ff);
}
.badge {
  display: grid;
  place-items: center;
  background: white;
  border-radius: 16px;
  width: 48px;
  height: 48px;
}
.title {
  font-size: 16px;
  font-weight: 650;
}
.news .title {
  font-size: 19px;
}
.copy {
  flex: 1;
}
.detail {
  display: block;
  font-size: 14px;
  line-height: 1.65;
  margin-top: 5px;
  color: #686c7b;
}
</style>
