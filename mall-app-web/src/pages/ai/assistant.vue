<template>
  <view class="assistant-page">
    <view class="workspace">
      <JoyConversation :help-only="helpOnly" />
    </view>
    <view class="controls">
      <view class="title">
        <JoyIcon name="sparkle" color="#6642c7" :size="26" />
        {{ helpOnly ? '订单与售后' : 'AI 智能导购' }}
      </view>
      <text v-if="helpOnly" class="hint"
        >在这里咨询订单、物流和售后问题。点击回答下方的文章标题，就能查看帮助原文。</text
      >
      <text v-else class="hint">用型号或用途找商品，也可以咨询订单和售后问题。</text>
      <view class="buttons">
        <button class="reset-btn" @click="reset"><JoyIcon name="plus" :size="16" />新会话</button>
        <button v-if="helpOnly" class="switch-btn" @click="goShopping">切换到导购</button>
        <button
          v-else-if="keyword"
          class="eval-btn"
          :disabled="evaluating || loading"
          @click="runHybridEval"
        >
          {{ evaluating ? '检索中…' : evalText ? '收起召回来源' : '查看召回来源' }}
        </button>
        <button class="help-link" @click="goHelp"
          >帮助中心<JoyIcon name="chevron-right" :size="13"
        /></button>
      </view>
      <text v-if="!helpOnly && evalText" class="eval-text">{{ evalText }}</text>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import JoyConversation from '@/components/JoyConversation.vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useAiChat } from '@/composables/useAiChat'
import { hybridSearchAPI, isAiBusinessError } from '@/apis/ai'

const helpOnly = ref(false)
const { messages, send, reset, loading } = useAiChat(helpOnly)
const keyword = computed(() => messages.value.at(-1)?.keyword)
const evaluating = ref(false)
const evalText = ref('')
watch(keyword, () => {
  evalText.value = ''
})

async function runHybridEval() {
  const message = messages.value.at(-1)
  if (helpOnly.value || !message?.keyword || evaluating.value) return
  if (evalText.value) {
    evalText.value = ''
    return
  }
  evaluating.value = true
  try {
    const result = await hybridSearchAPI(message.keyword, 10)
    if (message !== messages.value.at(-1)) return
    const both = result.items.filter((item) => item.source === 'both').length
    evalText.value = `关键词 ${result.esCount} 条 · 向量 ${result.vectorCount} 条\nRRF 合并 ${
      result.items.length
    } 条，双路命中 ${both} 条\n${result.degraded ? '降级检索' : '来源'} · ${result.source}`
  } catch (e) {
    if (message === messages.value.at(-1))
      evalText.value = isAiBusinessError(e) ? e.message : '暂时无法查看来源，请稍后重试。'
  } finally {
    evaluating.value = false
  }
}

function goHelp() {
  uni.navigateTo({ url: '/pages/help/index' })
}

function goShopping() {
  uni.redirectTo({ url: '/pages/ai/assistant' })
}

onLoad((options) => {
  helpOnly.value = options?.helpOnly === '1'
  if (helpOnly.value) {
    uni.setNavigationBarTitle({ title: '订单与售后' })
    // 帮助中心仅在内存中传递草稿，必须由用户确认发送。
    return
  }
  const preset = options?.question
  if (preset) {
    // 同时兼容 H5 路由已解码的文字和其他端保留的 URL 编码。
    let question = preset
    if (/%[0-9a-f]{2}/i.test(preset)) {
      try {
        question = decodeURIComponent(preset)
      } catch {
        // 含有百分号的原始文本保留原样。
      }
    }
    void send(question)
  }
})
</script>

<style scoped>
.assistant-page {
  display: flex;
  flex-direction: column;
  max-width: 1200px;
  margin: auto;
  height: calc(100vh - var(--joy-top, var(--window-top, 0px)) - var(--window-bottom, 0px));
  height: calc(100dvh - var(--joy-top, var(--window-top, 0px)) - var(--window-bottom, 0px));
}
.workspace {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}
.title,
.hint {
  display: none;
}
.controls {
  background: white;
  padding: 0 12px calc(10px + env(safe-area-inset-bottom));
}
.buttons,
button {
  display: flex;
  align-items: center;
  justify-content: space-around;
  gap: 5px;
}
button {
  background: none;
  margin: 0;
  padding: 0;
  font-size: 13px;
  line-height: 36px;
  color: #454958;
}
button:hover {
  color: #6642c7;
}
.eval-btn,
.switch-btn {
  color: #6642c7;
}
.eval-btn[disabled] {
  color: #888a96;
  background: none;
}
.eval-text {
  display: block;
  color: #55506f;
  font-size: 13px;
  line-height: 1.7;
  white-space: pre-wrap;
  background: #f6f4ff;
  border-radius: 14px;
  padding: 10px 14px;
}
@media (min-width: 900px) {
  .assistant-page {
    flex-direction: row-reverse;
    gap: 24px;
    padding: 28px 0;
    width: calc(100% - 64px);
    max-height: 960px;
    min-height: 530px;
  }
  .workspace {
    border-radius: 22px;
    overflow: hidden;
    border: 1px solid #ebe9f6;
  }
  .controls {
    width: 292px;
    padding: 28px 22px;
    align-self: start;
    border-radius: 22px;
  }
  .title {
    display: flex;
    align-items: center;
    gap: 10px;
    font-size: 22px;
    font-weight: 700;
  }
  .hint {
    color: #727686;
    font-size: 14px;
    line-height: 1.7;
    display: block;
    margin: 16px 0 22px;
  }
  .buttons {
    display: grid;
    gap: 12px;
    grid-template-columns: 1fr;
  }
  button {
    font-size: 14px;
    font-weight: 600;
    justify-content: center;
    line-height: 44px;
    border-radius: 22px;
  }
  .reset-btn,
  .reset-btn:hover {
    background: #181a27;
    color: white;
  }
  .switch-btn,
  .eval-btn,
  .eval-btn[disabled] {
    background: #f6f4ff;
  }
}
</style>
