<template>
  <view class="conversation" :class="{ compact }">
    <scroll-view class="chat-scroll" scroll-y :scroll-into-view="anchor">
      <view v-if="!messages.length" class="intro">
        <image src="/static/joy/assistant.webp" mode="aspectFit" />
        <text class="hello">今天想找点什么？</text>
        <text>告诉我商品名称、型号或使用场景</text>
        <view class="suggestions">
          <button v-for="tip in quickTips" :key="tip" class="quick-chip" @click="send(tip)">
            <JoyIcon name="search" :size="16" color="#7758cc" />{{ tip }}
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
        <view v-if="loading" class="thinking">正在挑选商品…</view>
      </view>
    </scroll-view>
    <view class="input-bar">
      <input
        v-model="input"
        class="chat-input"
        placeholder="输入想找的商品或需求"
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
import { nextTick, ref, watch } from 'vue'
import ProductCard from '@/components/ProductCard.vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useAiChat, type ChatMessage } from '@/composables/useAiChat'
defineProps<{ compact?: boolean }>()
const { messages, loading, input, send } = useAiChat()
const quickTips = ['iPhone 17e', '无线耳机', '轻薄笔记本']
const anchor = ref('')
const providerNames: Record<string, string> = {
  deepseek: 'DeepSeek',
  openai: 'OpenAI',
  anthropic: 'Claude',
  gemini: 'Gemini',
  qwen: '通义千问',
  glm: '智谱',
  moonshot: 'Kimi',
  doubao: '豆包',
  siliconflow: '硅基流动',
  'openai-compatible': '自定义模型',
  dify: 'Dify',
}
function describeSources(msg: ChatMessage) {
  if (msg.gatewaySource !== 'provider' || !msg.provider || msg.provider === 'mock') {
    return (msg.degraded ? '降级检索' : '推荐来源') + ' · ' + msg.source
  }
  const sourceNames: Record<string, string> = {
    both: '混合检索',
    es: '关键词检索',
    vector: '向量检索',
    keyword_search: '关键词兜底',
  }
  const search = msg.items.length
    ? sourceNames[msg.searchSource || ''] || '商品检索'
    : '暂无匹配商品'
  return (providerNames[msg.provider] || msg.provider) + ' · ' + search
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
  padding: 22px 10px;
}
.intro image {
  width: 144px;
  height: 144px;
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
  gap: 10px;
  width: min(100%, 310px);
  margin: 28px 0;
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
  padding: 13px 16px;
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
  }
  .conversation:not(.compact) .item-list {
    max-width: 540px;
  }
}
</style>
