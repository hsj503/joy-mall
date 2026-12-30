<template>
  <view class="conversation" :class="{ compact }">
    <scroll-view class="chat-scroll" scroll-y :scroll-into-view="anchor">
      <view v-if="!messages.length" class="intro">
        <image src="/static/joy/assistant.webp" mode="aspectFit" />
        <text class="hello">{{ helpOnly ? '需要什么帮助？' : '今天想了解什么？' }}</text>
        <text>{{
          helpOnly ? '咨询订单、物流和售后，查看帮助原文' : '帮你挑商品，也能解答订单和售后问题'
        }}</text>
        <view class="suggestions">
          <button
            v-for="tip in quickTips"
            :key="tip.text"
            class="quick-chip"
            @click="send(tip.text)"
          >
            <JoyIcon :name="tip.icon" :size="16" color="#7758cc" />{{ tip.text }}
            <JoyIcon name="arrow-right" :size="16" color="#7758cc" />
          </button>
        </view>
      </view>
      <view v-else class="history" aria-live="polite">
        <view
          v-for="(msg, index) in messages"
          :id="'chat-row-' + index"
          :key="index"
          class="message"
          :class="msg.role"
        >
          <view class="bubble">{{ msg.content }}</view>
          <view v-if="msg.citations?.length" class="citations">
            <text class="citation-heading">参考文章</text>
            <button
              v-for="article in msg.citations"
              :key="article.id"
              class="citation-link"
              :aria-label="'查看帮助原文 ' + article.title"
              @click="openHelp(article.id)"
            >
              <text>{{ article.title }}</text>
              <JoyIcon name="chevron-right" :size="16" color="#6047c9" />
            </button>
          </view>
          <button v-else-if="msg.citations?.length === 0" class="help-link" @click="openHelp()">
            浏览帮助中心<JoyIcon name="arrow-right" :size="15" color="#6047c9" />
          </button>
          <view v-if="msg.items.length" class="item-list">
            <ProductCard
              v-for="item in msg.items"
              :key="item.skuId"
              :item="item"
              :keyword="msg.keyword"
              :request-id="msg.requestId"
            />
          </view>
          <text
            v-if="
              msg.source &&
              !msg.source.startsWith('ai_business_error') &&
              msg.source !== 'frontend_fallback'
            "
            class="meta"
          >
            {{ describeSources(msg) }}
          </text>
        </view>
        <view v-if="loading" class="thinking">正在查找相关信息…</view>
      </view>
    </scroll-view>
    <view class="input-bar">
      <input
        v-model="input"
        class="chat-input"
        :placeholder="helpOnly ? '咨询订单、物流或售后' : '找商品，或咨询订单和售后'"
        confirm-type="send"
        :maxlength="200"
        @confirm="send(input)"
      />
      <button class="send-btn" :disabled="loading || !input.trim()" @click="send(input)">
        发送<JoyIcon name="send" :size="15" color="#ffffff" />
      </button>
    </view>
  </view>
</template>
<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import ProductCard from '@/components/ProductCard.vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useAiChat } from '@/composables/useAiChat'
import { describeSources } from '@/utils/chat'
const props = defineProps<{ compact?: boolean; helpOnly?: boolean }>()
const emit = defineEmits<{ navigate: [] }>()
const { messages, loading, input, send } = useAiChat(() => !!props.helpOnly)
const shoppingTips = [
  { icon: 'search', text: 'iPhone 17e' },
  { icon: 'search', text: '无线耳机' },
  { icon: 'search', text: '轻薄笔记本' },
]
const helpTips = [
  { icon: 'box', text: '待付款的订单怎么取消？' },
  { icon: 'message', text: '退货运费谁承担？' },
]
const quickTips = computed(() =>
  props.helpOnly
    ? [...helpTips, { icon: 'truck', text: '在哪里查看快递单号？' }]
    : [...shoppingTips, ...helpTips],
)
const anchor = ref('')
function openHelp(articleId?: number) {
  uni.navigateTo({
    url: '/pages/help/index' + (articleId ? '?articleId=' + articleId : ''),
    success: () => emit('navigate'),
  })
}
// 长回复从第一张商品卡开始读，避免直接滚到最后一件商品。
watch(
  () => messages.value.length,
  async (count) => {
    await nextTick()
    anchor.value = count ? 'chat-row-' + (count - 1) : ''
  },
  { immediate: true },
)
</script>
<style scoped>
.conversation {
  display: flex;
  flex-direction: column;
  min-height: 0;
  flex: 1;
  background: linear-gradient(160deg, #f0edff, #f6f7fc 48%, #fff 92%);
}
.chat-scroll {
  height: 0;
  flex: 1;
  overscroll-behavior: contain;
}
.intro {
  min-height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #686a7c;
  font-size: 14px;
  padding: 16px 10px;
}
.intro image {
  width: 124px;
  height: 124px;
  mix-blend-mode: multiply;
}
.hello {
  font-size: 24px;
  font-weight: 740;
  color: #181a27;
  margin: 6px 0 8px;
}
.suggestions {
  display: grid;
  gap: 8px;
  width: min(100%, 310px);
  margin: 20px 0;
}
button {
  margin: 0;
  line-height: 1.4;
  font-size: 14px;
}
.quick-chip,
.input-bar,
.send-btn {
  display: flex;
  align-items: center;
  gap: 9px;
}
.quick-chip {
  background: #fff;
  color: #373949;
  border: 1px solid #eceaf6;
  border-radius: 14px;
  padding: 11px 16px;
}
.quick-chip:hover {
  border-color: #bcb1ef;
}
.quick-chip :last-child {
  margin-left: auto;
}
.compact .intro image {
  width: 100px;
  height: 100px;
}
.compact .hello {
  font-size: 20px;
}
.compact .suggestions {
  margin: 18px 0 0;
}
.history {
  padding: 18px 16px 4px;
}
.message {
  margin-bottom: 16px;
  display: flex;
  align-items: flex-start;
  flex-direction: column;
  gap: 9px;
}
.bubble {
  border-radius: 5px 16px 16px;
  background: #fff;
  color: #181a27;
  font-size: 14px;
  line-height: 1.65;
  padding: 12px 16px;
  max-width: 100%;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.user .bubble {
  border-radius: 16px 16px 5px;
  background: #6047c9;
  color: white;
  align-self: flex-end;
  max-width: 84%;
}
.citations {
  width: min(100%, 480px);
  padding: 12px 14px 3px;
  border-radius: 14px;
  background: #f1eeff;
}
.citation-heading {
  display: block;
  color: #696181;
  font-size: 12px;
}
.citation-link,
.help-link {
  color: #6047c9;
  background: none;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 0;
  text-align: left;
  white-space: normal;
  overflow-wrap: anywhere;
  font-weight: 600;
  border-radius: 0;
}
.citation-link {
  justify-content: space-between;
  width: 100%;
}
.citation-link + .citation-link {
  border-top: 1px solid #e3def6;
}
.citation-link:hover,
.help-link:hover {
  color: #432ba0;
  text-decoration: underline;
}
.item-list {
  display: grid;
  width: 100%;
  gap: 8px;
  grid-template-columns: minmax(0, 1fr);
}
.meta,
.thinking {
  color: #747888;
  font-size: 12px;
}
.input-bar {
  background: white;
  border: 1px solid #e6e4f1;
  border-radius: 28px;
  margin: 10px 14px;
  padding: 6px 6px 6px 18px;
  box-shadow: 0 5px 20px #2820450a;
}
.input-bar:focus-within {
  border-color: #afa1ec;
}
.chat-input {
  font-size: 15px;
  min-width: 0;
  flex: 1;
  height: 40px;
}
.send-btn {
  font-weight: 600;
  height: 40px;
  color: white;
  border-radius: 20px;
  background: #6047c9;
  padding: 0 16px;
  gap: 5px;
}
.send-btn[disabled] {
  background: #9183cb;
  color: #fff;
}
@media (min-width: 900px) {
  .conversation:not(.compact) .history {
    padding: 24px 32px 4px;
  }
  .conversation:not(.compact) .input-bar {
    margin: 16px 30px 24px;
  }
  .conversation:not(.compact) .bubble {
    font-size: 15px;
    max-width: min(100%, 640px);
  }
  .conversation:not(.compact) .item-list {
    max-width: 540px;
  }
}
</style>
