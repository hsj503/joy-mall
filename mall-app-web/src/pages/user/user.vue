<template>
  <view class="member">
    <view class="account">
      <view class="toolbar">
        <text class="heading">个人中心</text>
        <button class="round" aria-label="消息通知" @click="go('/pages/notice/notice', true)">
          <JoyIcon name="bell" :size="20" />
        </button>
        <button class="round" aria-label="账户设置" @click="go('/pages/set/set', true)">
          <JoyIcon name="settings" :size="20" />
        </button>
      </view>
      <view class="columns">
        <view class="profile">
          <view class="profile-main">
            <view class="avatar">
              <image v-if="info?.icon" :src="info.icon" mode="aspectFill" />
              <JoyIcon v-else name="user" :size="30" color="#b93c69" />
            </view>
            <view class="who">
              <text class="name clamp">{{
                info?.nickname || info?.username || '欢迎来到 JoyMall'
              }}</text>
              <text class="caption">{{ info ? 'JoyMall 会员' : '登录后查看订单与收藏' }}</text>
            </view>
          </view>
          <button v-if="!info" class="login" @click="go('/pages/public/login', true)">
            登录 / 注册 <JoyIcon name="arrow-right" color="#fff" :size="17" />
          </button>
          <view class="stats">
            <view
              ><text>{{ info?.integration ?? '—' }}</text
              >积分</view
            >
            <view
              ><text>{{ info?.growth ?? '—' }}</text
              >成长值</view
            >
            <view class="interactive" @click="go('/pages/coupon/couponList')">
              <text>{{ couponCount ?? '—' }}</text
              >优惠券
            </view>
          </view>
        </view>
        <view class="panel orders">
          <view class="bar">
            <text>我的订单</text>
            <button class="link" @click="go('/pages/order/order?state=0')">
              全部订单 <JoyIcon name="chevron-right" :size="14" color="#727686" />
            </button>
          </view>
          <view class="shortcuts">
            <button
              v-for="entry in orders"
              :key="entry.label"
              @click="go('/pages/order/order?state=' + entry.state)"
            >
              <JoyIcon :name="entry.icon" :size="24" />
              {{ entry.label }}
            </button>
          </view>
        </view>
        <view class="panel tools">
          <text class="title">常用服务</text>
          <view class="tool-grid">
            <button v-for="entry in tools" :key="entry.path" @click="go(entry.path, entry.open)">
              <view class="tool-icon"
                ><JoyIcon :name="entry.icon" :size="20" color="#dd2852"
              /></view>
              {{ entry.label }}
              <view class="chevron"
                ><JoyIcon name="chevron-right" :size="16" color="#a6a9b5"
              /></view>
            </button>
          </view>
        </view>
        <button class="guide" @click="go('/pages/ai/assistant', true)">
          <JoyIcon name="sparkle" :size="25" color="#9b7df5" />
          <view class="guide-text">
            <text>AI 智能导购</text>
            按用途和预算挑选商品
          </view>
          <JoyIcon name="arrow-right" :size="22" color="#6043a3" />
        </button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useMemberStore } from '@/stores/member'
import { getMemberCouponListAPI } from '@/apis/coupon'
import JoyIcon from '@/components/JoyIcon.vue'

const store = useMemberStore()
const info = computed(() => store.memberInfo)
const couponCount = ref<number | null>(null)
const orders = [
  { icon: 'credit', label: '待付款', state: 1 },
  { icon: 'box', label: '待发货', state: 5 },
  { icon: 'truck', label: '待收货', state: 2 },
  { icon: 'check', label: '已完成', state: 3 },
] as const
const tools = [
  { label: '我的收藏', icon: 'heart', path: '/pages/user/productCollection' },
  { label: '我的足迹', icon: 'clock', path: '/pages/user/readHistory' },
  { label: '关注品牌', icon: 'star', path: '/pages/user/brandAttention' },
  { label: '收货地址', icon: 'location', path: '/pages/address/address' },
  { label: '优惠券', icon: 'coupon', path: '/pages/coupon/couponList' },
  { label: '帮助中心', icon: 'message', path: '/pages/help/index', open: true },
].map((entry) => ({ open: false, ...entry }))

function go(url: string, open = false) {
  uni.navigateTo({ url: open || info.value ? url : '/pages/public/login' })
}

onShow(async () => {
  couponCount.value = null
  const memberId = info.value?.id
  if (!memberId) return
  try {
    const result = await getMemberCouponListAPI(0)
    if (info.value?.id === memberId) couponCount.value = result.data.length
  } catch {
    // 券接口不可用时其他账户入口仍可访问。
  }
})
</script>

<style scoped lang="scss">
.member {
  min-height: calc(100vh - var(--joy-top, 0px) - var(--window-bottom, 0px));
  color: #181a27;
  background: #f5f6f8;
}
.account {
  max-width: 1264px;
  margin: auto;
  padding: calc(16px + var(--status-bar-height, 0px)) 16px 30px;
}
button {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  margin: 0;
  font-size: 14px;
  background: none;
  line-height: 1.4;
  color: inherit;
  cursor: pointer;
}
button:active {
  opacity: 0.72;
}
.toolbar,
.bar,
.profile-main,
.stats {
  display: flex;
  align-items: center;
}
.toolbar {
  gap: 10px;
  margin-bottom: 17px;
}
.heading {
  margin-right: auto;
  font-size: 23px;
  font-weight: 750;
}
.round {
  background: white;
  width: 39px;
  height: 39px;
  border-radius: 50%;
}
.columns {
  display: grid;
  gap: 14px;
}
.profile,
.panel,
.guide {
  border-radius: 20px;
  background: white;
  padding: 20px;
  min-width: 0;
}
.profile {
  background: radial-gradient(ellipse at top right, #e8dcff 0%, transparent 66%),
    linear-gradient(145deg, #ffe0e9, #fff0f1 75%);
}
.avatar {
  display: grid;
  place-items: center;
  height: 60px;
  width: 60px;
  border-radius: 50%;
  overflow: hidden;
  background: #fffb;
  border: 2px solid white;
  flex: none;
}
.who {
  min-width: 0;
  margin-left: 14px;
}
.name {
  font-size: 19px;
  font-weight: 700;
}
.caption {
  font-size: 13px;
  color: #746575;
  margin-top: 6px;
  display: block;
}
.login {
  color: white;
  background: #181a27;
  border-radius: 30px;
  padding: 11px 21px;
  gap: 10px;
  font-weight: 600;
  margin-top: 16px;
}
.stats {
  margin-top: 20px;
  border-top: 1px solid #fff;
  padding-top: 17px;
}
.stats > view {
  flex: 1;
  text-align: center;
  font-size: 12px;
  color: #726373;
}
.stats text {
  display: block;
  color: #181a27;
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 5px;
}
.interactive {
  cursor: pointer;
}
.bar {
  justify-content: space-between;
}
.bar,
.title {
  font-size: 17px;
  font-weight: 700;
}
.link {
  gap: 3px;
  font-size: 13px;
  color: #727686;
}
.shortcuts {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  margin: 21px -8px 0;
}
.shortcuts button {
  flex-direction: column;
  gap: 10px;
  font-size: 13px;
}
.tool-grid {
  margin-top: 10px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px 12px;
}
.tool-grid button {
  justify-content: start;
  gap: 9px;
  padding: 8px 0;
}
.tool-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  background: #fff0f4;
  border-radius: 12px;
}
.chevron {
  margin-left: auto;
  display: none;
}
.guide {
  background: linear-gradient(105deg, #eae7ff, #f6e9fa);
  gap: 13px;
}
.guide-text {
  flex: 1;
  text-align: left;
  font-size: 13px;
  color: #756984;
}
.guide-text text {
  display: block;
  font-size: 17px;
  font-weight: 700;
  margin-bottom: 3px;
  color: #281c3e;
}
@media (min-width: 900px) {
  .account {
    padding: 34px 32px;
  }
  .heading {
    font-size: 30px;
  }
  .toolbar {
    margin-bottom: 24px;
  }
  .columns {
    grid-template-columns: minmax(290px, 1fr) 2fr;
    gap: 22px;
    grid-template-rows: auto 1fr auto;
  }
  .profile,
  .panel,
  .guide {
    padding: 30px;
  }
  .profile {
    grid-row: 1/3;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
  }
  .profile-main {
    flex-direction: column;
    max-width: 100%;
  }
  .avatar {
    height: 88px;
    width: 88px;
  }
  .who {
    margin: 18px 0 0;
    max-width: 100%;
    text-align: center;
  }
  .login {
    padding-inline: 32px;
  }
  .stats {
    width: 100%;
    margin-top: 32px;
    padding-top: 24px;
  }
  .stats text {
    font-size: 25px;
  }
  .tools {
    grid-row: 2/4;
    grid-column: 2;
  }
  .bar,
  .title {
    font-size: 21px;
  }
  .tool-grid {
    gap: 4px 42px;
    margin-top: 16px;
  }
  .tool-grid button {
    padding: 14px 0;
    gap: 16px;
    font-size: 16px;
  }
  .shortcuts {
    margin: 28px 0 4px;
  }
  .shortcuts button {
    font-size: 15px;
  }
  .chevron {
    display: flex;
  }
  button:hover {
    color: #e0244e;
  }
  .login:hover {
    background: #36394e;
    color: white;
  }
  .guide {
    padding-inline: 24px;
  }
}
</style>
