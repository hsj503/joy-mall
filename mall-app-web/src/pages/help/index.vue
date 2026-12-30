<template>
  <view class="help">
    <view class="hero">
      <view class="title"><JoyIcon name="message" color="#d22250" :size="26" />需要什么帮助？</view>
      <view class="search">
        <JoyIcon name="search" color="#727686" :size="18" />
        <input
          v-model="keyword"
          aria-label="搜索常见问题"
          placeholder="搜索订单、物流或售后问题"
          :maxlength="200"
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
      <button class="guide" @click="openGuide">
        <view>
          <text>咨询订单与售后</text>
          <view>
            {{ keyword.trim() ? '带着问题去问 AI' : '问问 AI 助手' }}
            <JoyIcon name="arrow-right" :size="16" color="#6036be" />
          </view>
        </view>
        <image src="/static/joy/assistant.webp" mode="aspectFit" aria-hidden="true" />
      </button>
      <view class="questions" aria-live="polite">
        <view class="heading">常见问题</view>
        <view v-if="loading" class="empty">正在加载帮助文章…</view>
        <view v-else-if="failed || !articles.length" class="empty">
          {{ failed ? '暂时无法加载帮助文章，请稍后重试。' : '暂时没有已发布的帮助文章。' }}
          <button @click="loadArticles">
            <JoyIcon name="refresh" :size="16" color="#d22250" />重新加载
          </button>
        </view>
        <view v-else-if="!results.length" class="empty">
          没有找到匹配的问题
          <button @click="keyword = ''">查看全部问题</button>
        </view>
        <template v-else>
          <view v-if="requestedId && !linkedArticle && !keyword" class="notice">
            这篇文章暂时无法查看，你可以浏览其他问题。
          </view>
          <view v-for="article in results" :key="article.id" class="faq">
            <button
              :class="{ expanded: current === article.id }"
              :aria-expanded="current === article.id"
              @click="current = current === article.id ? undefined : article.id"
            >
              <text>{{ article.title }}</text>
              <JoyIcon
                :name="current === article.id ? 'minus' : 'plus'"
                :color="current === article.id ? '#d22250' : '#727686'"
                :size="18"
              />
            </button>
            <view v-if="current === article.id" class="answer">{{ article.content }}</view>
          </view>
        </template>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getHelpArticlesAPI, type HelpArticle } from '@/apis/ai'
import JoyIcon from '@/components/JoyIcon.vue'
import { useAiChat } from '@/composables/useAiChat'
import { useMemberStore } from '@/stores/member'
import { isHelpArticle } from '@/utils/chat'

const member = useMemberStore()
const { input: helpInput } = useAiChat(true)
const keyword = ref('')
const requestedId = ref('')
const current = ref<number>()
const articles = ref<HelpArticle[]>([])
const loading = ref(true)
const failed = ref(false)
const shortcuts = [
  { name: '我的订单', icon: 'box', url: '/pages/order/order?state=0' },
  { name: '收货地址', icon: 'location', url: '/pages/address/address' },
  { name: '优惠券', icon: 'coupon', url: '/pages/coupon/couponList' },
  { name: '我的收藏', icon: 'heart', url: '/pages/user/productCollection' },
]
const linkedArticle = computed(() =>
  articles.value.find((article) => String(article.id) === requestedId.value),
)
const results = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  if (query) {
    return articles.value.filter(({ title, content }) =>
      (title + '\n' + content).toLowerCase().includes(query),
    )
  }
  // 从对话跳转时，将引用的原文置顶展开，避免用户在列表中二次查找。
  const linked = linkedArticle.value
  return linked
    ? [linked, ...articles.value.filter((article) => article.id !== linked.id)]
    : articles.value
})

async function loadArticles() {
  loading.value = true
  failed.value = false
  try {
    const list = await getHelpArticlesAPI()
    articles.value = list.filter(isHelpArticle)
    current.value = linkedArticle.value?.id
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}

onLoad((options) => {
  requestedId.value = options?.articleId || ''
  void loadArticles()
})

function go(url: string) {
  uni.navigateTo({ url: member.hasLogin ? url : '/pages/public/login' })
}
function openGuide() {
  helpInput.value = keyword.value.trim()
  uni.navigateTo({ url: '/pages/ai/assistant?helpOnly=1' })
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
  min-width: 0;
  padding: 18px 18px 4px;
  overflow-wrap: anywhere;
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
.expanded {
  color: #d22250;
}
.answer {
  white-space: pre-wrap;
}
.answer,
.notice,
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
    gap: 5px;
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
    width: 74px;
    height: 74px;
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
    image {
      width: 94px;
      height: 94px;
    }
  }
  button:hover {
    color: #d22250;
  }
}
</style>
