<template>
  <view class="help">
    <view class="hero">
      <view class="title"><JoyIcon name="message" color="#d22250" :size="26" />需要什么帮助？</view>
      <view class="search">
        <JoyIcon name="search" color="#727686" :size="18" />
        <input
          v-model="keyword"
          aria-label="搜索常见问题"
          placeholder="搜索订单、优惠券等问题"
          confirm-type="search"
        />
        <button v-if="keyword" aria-label="清空搜索" @click="keyword = ''">
          <JoyIcon name="close" color="#727686" :size="17" />
        </button>
      </view>
    </view>

    <view class="columns">
      <view class="shortcuts">
        <button v-for="item in shortcuts" :key="item.url" @click="go(item.url)">
          <view class="symbol"><JoyIcon :name="item.icon" :size="21" color="#d22250" /></view>
          {{ item.name }}
          <view class="chevron"><JoyIcon name="chevron-right" :size="16" color="#878b99" /></view>
        </button>
      </view>
      <view class="questions">
        <view class="heading">常见问题</view>
        <view v-if="!results.length" class="empty">
          没有找到匹配的问题
          <button @click="keyword = ''">查看全部问题</button>
        </view>
        <view v-for="faq in results" :key="faq.question" class="faq">
          <button
            :aria-expanded="current === faq.question"
            @click="current = current === faq.question ? '' : faq.question"
          >
            <text>{{ faq.question }}</text>
            <JoyIcon
              :name="current === faq.question ? 'minus' : 'plus'"
              :color="current === faq.question ? '#d22250' : '#727686'"
              :size="18"
            />
          </button>
          <view v-if="current === faq.question" class="answer">{{ faq.answer }}</view>
        </view>
      </view>
      <button class="guide" @click="openGuide">
        <view>
          <text>不知道怎么选？</text>
          <view>问问 AI 导购 <JoyIcon name="arrow-right" :size="16" color="#6036be" /></view>
        </view>
        <image src="/static/joy/assistant.webp" mode="aspectFit" aria-hidden="true" />
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useMemberStore } from '@/stores/member'

const member = useMemberStore()
const keyword = ref('')
const current = ref('')
const shortcuts = [
  { name: '我的订单', icon: 'box', url: '/pages/order/order?state=0' },
  { name: '收货地址', icon: 'location', url: '/pages/address/address' },
  { name: '优惠券', icon: 'coupon', url: '/pages/coupon/couponList' },
  { name: '我的收藏', icon: 'heart', url: '/pages/user/productCollection' },
]
const faqs = [
  {
    question: '在哪里查看订单状态？',
    answer:
      '登录后打开「我的订单」，按待付款、待发货等状态筛选。点开「订单详情」可以核对商品和金额。秒杀订单请回到「限时秒杀」页面查询。',
  },
  {
    question: '怎样选择颜色和型号？',
    answer:
      '在商品详情页点「已选规格」，选择需要的颜色、型号等选项。确认价格和库存后加入购物车，再勾选要结算的商品。',
  },
  {
    question: '怎么添加或更换收货地址？',
    answer:
      '打开「收货地址」，点「新增地址」填写收件信息，或点已有地址旁的编辑图标修改。在提交订单前，也可以点结算页顶部的地址重新选择。',
  },
  {
    question: '领到的优惠券为什么不能用？',
    answer:
      '在「优惠券」里查看有效期、使用范围和金额门槛。结算页只列出当前订单可用的券，一次可选一张。',
  },
  {
    question: '提交订单后还能取消吗？',
    answer:
      '打开「我的订单」，在「待付款」里找到对应订单，点「取消订单」并确认。订单状态变化后，请以页面显示的操作为准。',
  },
  {
    question: '怎么查询秒杀结果？',
    answer:
      '登录后进入首页的「限时秒杀」，在参加过的活动下查询个人订单。订单可能需要一点时间生成，稍后可再刷新。每场活动每人限购一件，订单关闭后不能再次抢购同一场。',
  },
  {
    question: '退换货和售后规则在哪里看？',
    answer:
      '当前帮助中心暂未提供商家的退换货政策。请向商家核实适用条件、办理方式和运费，AI 导购的商品建议不能作为售后承诺。',
  },
]

const results = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  return faqs.filter(({ question, answer }) => (question + answer).toLowerCase().includes(query))
})

function go(url: string) {
  uni.navigateTo({ url: member.hasLogin ? url : '/pages/public/login' })
}
function openGuide() {
  uni.navigateTo({ url: '/pages/ai/assistant' })
}
</script>

<style scoped lang="scss">
.help {
  max-width: 1264px;
  margin: auto;
  padding: 16px 16px calc(24px + env(safe-area-inset-bottom));
  color: #181a27;
}
button {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 0;
  padding: 0;
  background: none;
  border-radius: 0;
  color: inherit;
  font-size: 14px;
  line-height: 1.5;
  text-align: left;
  white-space: normal;
}
button::after {
  border: none;
}
button:active {
  opacity: 0.72;
}
.hero {
  padding: 22px 16px 16px;
  border-radius: 20px;
  background: linear-gradient(115deg, #ffe2ea, #f1edff);
}
.title,
.search,
.guide view view {
  display: flex;
  align-items: center;
  gap: 8px;
}
.title {
  font-size: 21px;
  font-weight: 750;
}
.search {
  margin-top: 16px;
  height: 44px;
  padding-left: 15px;
  border-radius: 25px;
  background: #fff;
  font-size: 14px;
  input {
    min-width: 0;
    flex: 1;
  }
  button {
    width: 40px;
    height: 100%;
    justify-content: center;
  }
}
.columns {
  display: grid;
  gap: 14px;
  margin-top: 14px;
}
.shortcuts,
.questions,
.guide {
  background: white;
  border-radius: 18px;
}
.shortcuts {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  padding: 16px 4px;
  button {
    flex-direction: column;
    gap: 7px;
    font-size: 13px;
  }
}
.symbol {
  display: grid;
  place-items: center;
  width: 39px;
  height: 39px;
  border-radius: 14px;
  background: #fff1f4;
}
.chevron {
  display: none;
}
.questions {
  padding: 18px 18px 4px;
}
.heading {
  font-size: 18px;
  font-weight: 700;
  margin-bottom: 6px;
}
.faq + .faq {
  border-top: 1px solid #eff0f4;
}
.faq button {
  width: 100%;
  gap: 10px;
  padding: 16px 0;
  font-weight: 550;
}
.answer,
.empty {
  padding-bottom: 16px;
  font-size: 14px;
  line-height: 1.8;
  color: #606575;
}
.empty {
  padding: 28px 0;
  text-align: center;
  button {
    margin: 8px auto 0;
    color: #d22250;
  }
}
.guide {
  width: 100%;
  padding: 8px 10px 8px 20px;
  background: #eae7ff;
  color: #6036be;
  text {
    display: block;
    font-size: 17px;
    font-weight: 700;
    margin-bottom: 7px;
    color: #181a27;
  }
  image {
    width: 94px;
    height: 94px;
    mix-blend-mode: multiply;
  }
}
@media (min-width: 900px) {
  .help {
    padding: 30px 32px 64px;
  }
  .hero {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 34px;
  }
  .title {
    font-size: 28px;
    gap: 14px;
  }
  .search {
    margin-top: 0;
    width: 50%;
    max-width: 500px;
    height: 48px;
  }
  .columns {
    grid-template-columns: minmax(0, 1fr) 296px;
    grid-template-rows: auto 1fr;
    align-items: start;
    gap: 20px;
    margin-top: 22px;
  }
  .questions {
    grid-area: 1 / 1 / 3 / 2;
    padding: 28px 32px 10px;
  }
  .heading {
    font-size: 22px;
    margin-bottom: 12px;
  }
  .faq button {
    padding: 20px 0;
    font-size: 16px;
  }
  .shortcuts {
    grid-template-columns: 1fr;
    padding: 10px 22px;
    button {
      flex-direction: row;
      gap: 14px;
      font-size: 15px;
      padding: 12px 0;
    }
  }
  .chevron {
    display: block;
    margin-left: auto;
  }
  .guide {
    padding: 16px 10px 16px 22px;
  }
  button:hover {
    color: #d22250;
  }
}
</style>
