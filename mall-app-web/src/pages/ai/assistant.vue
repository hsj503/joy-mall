<template>
  <view class="assistant-page">
    <view class="status-bar">
      <text class="status-title">AI 智能导购</text>
      <text class="status-source">来源：{{ lastSource || '—' }}</text>
      <text class="status-degraded" :class="{ active: lastDegraded }">
        {{ lastDegraded ? '降级检索' : '正常链路' }}
      </text>
    </view>

    <scroll-view class="chat-scroll" scroll-y :scroll-top="scrollTop" :scroll-with-animation="true">
      <view v-for="(msg, index) in messages" :key="index" class="msg-row" :class="'msg-' + msg.role">
        <view class="bubble">
          <text class="bubble-text">{{ msg.content }}</text>
          <view v-if="msg.items && msg.items.length" class="item-list">
            <ProductCard
              v-for="(item, itemIndex) in msg.items"
              :key="itemIndex"
              :item="item"
              :request-id="msg.requestId"
              :keyword="lastKeyword"
            />
          </view>
          <text v-if="msg.source" class="bubble-meta">source: {{ msg.source }}</text>
        </view>
      </view>
      <view v-if="loading" class="msg-row msg-assistant">
        <view class="bubble"><text class="bubble-text">正在检索商品…</text></view>
      </view>
    </scroll-view>

    <view class="quick-row">
      <text v-for="(tip, tipIndex) in quickTips" :key="tipIndex" class="quick-chip" @click="handleQuick(tip)">
        {{ tip }}
      </text>
    </view>

    <view class="input-bar">
      <input
        class="chat-input"
        v-model="input"
        placeholder="描述预算 / 场景，例如：2000 元以内拍照手机"
        confirm-type="send"
        :disabled="loading"
        @confirm="handleSend"
      />
      <button class="send-btn" size="mini" :disabled="loading || !input.trim()" @click="handleSend">发送</button>
      <button class="reset-btn" size="mini" @click="reset">新会话</button>
    </view>

    <view class="eval-section">
      <view class="eval-header">
        <text class="eval-title">混合检索 · RRF</text>
        <button class="eval-btn" size="mini" :disabled="evaluating" @click="runHybridEval">
          {{ evaluating ? '检索中…' : '查看召回来源' }}
        </button>
      </view>
      <text v-if="evalText" class="eval-text">{{ evalText }}</text>
      <text class="help-link" @click="goHelp">前往帮助中心 →</text>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
// uni-app 生命周期必须从 @dcloudio/uni-app 导入，不能从 vue 导入（vite build 会报错）
import { onLoad } from '@dcloudio/uni-app'
import ProductCard from '@/components/ProductCard.vue'
import { useAiChat } from '@/composables/useAiChat'
import { hybridSearchAPI } from '@/apis/ai'
import type { HybridSearchResult } from '@/apis/ai'

const quickTips = ['2000 元以内拍照手机', '再便宜点', '适合送人的手机']
const scrollTop = ref<number>(0)
const lastKeyword = ref<string>('')
const evaluating = ref<boolean>(false)
const evalText = ref<string>('')

const { messages, input, loading, lastSource, lastDegraded, send, reset } = useAiChat()

watch(
  () => messages.value.length,
  () => {
    scrollTop.value = scrollTop.value === 999999 ? 999998 : 999999
  }
)

const questionOf = computed(() => {
  for (let i = messages.value.length - 1; i >= 0; i--) {
    if (messages.value[i].role === 'user') {
      return messages.value[i].content
    }
  }
  return ''
})

const handleSend = () => {
  lastKeyword.value = input.value.trim() || questionOf.value
  void send(input.value)
}

const handleQuick = (tip: string) => {
  lastKeyword.value = tip
  void send(tip)
}

/** 调用 /search/hybrid 展示纯 ES 与混合召回的覆盖对比 */
const runHybridEval = async () => {
  const keyword = lastKeyword.value || questionOf.value || '拍照手机'
  evaluating.value = true
  try {
    const result: HybridSearchResult = await hybridSearchAPI(keyword, 10, 60)
    const bothCount = result.items.filter((item) => item.source === 'both').length
    evalText.value =
      `关键词「${keyword}」：关键词召回 ${result.esCount} 条，向量召回 ${result.vectorCount} 条，` +
      `RRF(k=${result.rrfK}) 融合后返回 ${result.items.length} 条，其中双路命中 ${bothCount} 条；` +
      `source=${result.source}，degraded=${result.degraded}。`
  } catch (e) {
    evalText.value = '混合检索接口暂不可用（请确认 mall-ai 8083 已启动），导购对话已自动降级。'
  } finally {
    evaluating.value = false
  }
}

const goHelp = () => {
  uni.navigateTo({ url: '/pages/help/index' })
}

onLoad((options) => {
  const preset = options && (options as Record<string, string>).question
  if (preset) {
    lastKeyword.value = decodeURIComponent(preset)
    void send(decodeURIComponent(preset))
  }
})
</script>

<style scoped>
.assistant-page {
  display: flex;
  flex-direction: column;
  height: calc(100vh - var(--window-top, 0px) - var(--window-bottom, 0px));
  min-height: 0;
  background: #f8f8f8;
}
.status-bar {
  display: flex;
  align-items: center;
  padding: 20rpx 24rpx;
  background: #ffffff;
}
.status-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #303133;
  margin-right: 16rpx;
}
.status-source {
  font-size: 22rpx;
  color: #909399;
  flex: 1;
}
.status-degraded {
  font-size: 22rpx;
  color: #67c23a;
  background: #f0f9eb;
  padding: 4rpx 14rpx;
  border-radius: 20rpx;
}
.status-degraded.active {
  color: #e6a23c;
  background: #fdf6ec;
}
.chat-scroll {
  flex: 1;
  min-height: 0;
  height: 0;
  width: 100%;
  box-sizing: border-box;
  padding: 16rpx 24rpx;
}
.msg-row {
  display: flex;
  margin-bottom: 20rpx;
}
.msg-user {
  justify-content: flex-end;
}
.msg-assistant {
  justify-content: flex-start;
}
.bubble {
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
  overflow-wrap: anywhere;
  background: #ffffff;
  border-radius: 16rpx;
  padding: 18rpx;
}
.msg-user .bubble {
  background: #fa436a;
}
.msg-user .bubble-text {
  color: #ffffff;
}
.bubble-text {
  font-size: 27rpx;
  color: #303133;
  line-height: 40rpx;
}
.bubble-meta {
  display: block;
  margin-top: 10rpx;
  font-size: 20rpx;
  color: #c0c4cc;
}
.item-list {
  margin-top: 12rpx;
}
.quick-row {
  display: flex;
  flex-wrap: wrap;
  padding: 12rpx 24rpx 4rpx;
}
.quick-chip {
  font-size: 22rpx;
  color: #606266;
  border: 1rpx solid #dcdfe6;
  background: #ffffff;
  border-radius: 24rpx;
  padding: 6rpx 18rpx;
  margin: 0 12rpx 12rpx 0;
}
.input-bar {
  display: flex;
  align-items: center;
  padding: 12rpx 24rpx;
  background: #ffffff;
}
.chat-input {
  flex: 1;
  height: 72rpx;
  background: #f2f3f5;
  border-radius: 36rpx;
  padding: 0 24rpx;
  font-size: 26rpx;
}
.send-btn,
.reset-btn {
  margin: 0 0 0 12rpx;
  border-radius: 32rpx;
  font-size: 24rpx;
}
.send-btn {
  background: #fa436a;
  color: #ffffff;
}
.reset-btn {
  background: #f2f3f5;
  color: #606266;
}
.eval-section {
  margin: 20rpx 24rpx 40rpx;
  padding: 20rpx;
  background: #ffffff;
  border-radius: 16rpx;
}
.eval-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.eval-title {
  font-size: 26rpx;
  font-weight: bold;
  color: #303133;
}
.eval-btn {
  margin: 0;
  background: #ecf5ff;
  color: #409eff;
  font-size: 22rpx;
}
.eval-text {
  display: block;
  margin-top: 16rpx;
  font-size: 24rpx;
  color: #606266;
  line-height: 38rpx;
}
.help-link {
  display: block;
  margin-top: 20rpx;
  font-size: 24rpx;
  color: #409eff;
}
</style>
