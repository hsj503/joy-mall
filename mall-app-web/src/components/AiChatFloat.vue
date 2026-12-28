<template>
  <view class="ai-float-root">
    <!-- 悬浮入口按钮 -->
    <view v-if="!open" class="float-button" @click="open = true">
      <text class="float-icon">AI</text>
      <text class="float-label">导购</text>
    </view>

    <!-- 浮窗对话面板 -->
    <view v-else class="float-panel">
      <view class="panel-header">
        <view class="header-left">
          <text class="panel-title">AI 智能导购</text>
          <text v-if="lastDegraded" class="badge badge-warn">降级</text>
          <text v-else-if="lastSource" class="badge">{{ lastSource }}</text>
        </view>
        <text class="panel-close" @click="open = false">×</text>
      </view>

      <scroll-view class="panel-body" scroll-y :scroll-top="scrollTop" :scroll-with-animation="true">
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
            <text v-if="msg.degraded" class="degraded-tip">已启用降级检索</text>
          </view>
        </view>
        <view v-if="loading" class="msg-row msg-assistant">
          <view class="bubble"><text class="bubble-text">正在为您挑选商品…</text></view>
        </view>
      </scroll-view>

      <view class="quick-row">
        <text
          v-for="(tip, tipIndex) in quickTips"
          :key="tipIndex"
          class="quick-chip"
          @click="handleQuick(tip)"
        >{{ tip }}</text>
      </view>

      <view class="panel-footer">
        <input
          class="chat-input"
          v-model="input"
          placeholder="说说你想买什么…"
          confirm-type="send"
          :disabled="loading"
          @confirm="handleSend"
        />
        <button class="send-btn" size="mini" :disabled="loading || !input.trim()" @click="handleSend">
          发送
        </button>
      </view>

      <view class="panel-links">
        <text class="link" @click="goAssistant">打开完整对话页</text>
        <text class="link" @click="goHelp">帮助中心</text>
        <text class="link" @click="reset">新会话</text>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import ProductCard from '@/components/ProductCard.vue'
import { useAiChat } from '@/composables/useAiChat'

const open = ref<boolean>(false)
const scrollTop = ref<number>(0)
const lastKeyword = ref<string>('')
const quickTips = ['2000 元以内拍照手机', '再便宜点', '适合送人的手机']

const { messages, input, loading, lastSource, lastDegraded, send, reset } = useAiChat()

// 消息变化时把滚动条推到底部（H5 / 小程序均生效）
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

const goAssistant = () => {
  open.value = false
  uni.navigateTo({ url: '/pages/ai/assistant' })
}

const goHelp = () => {
  open.value = false
  uni.navigateTo({ url: '/pages/help/index' })
}
</script>

<style scoped>
.ai-float-root {
  position: fixed;
  right: 24rpx;
  bottom: 140rpx;
  z-index: 999;
}
.float-button {
  width: 108rpx;
  height: 108rpx;
  border-radius: 54rpx;
  background: #fa436a;
  color: #ffffff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  box-shadow: 0 6rpx 20rpx rgba(250, 67, 106, 0.4);
}
.float-icon {
  font-size: 32rpx;
  font-weight: bold;
  line-height: 36rpx;
}
.float-label {
  font-size: 20rpx;
  line-height: 28rpx;
}
.float-panel {
  width: 620rpx;
  max-height: 900rpx;
  background: #f8f8f8;
  border-radius: 20rpx;
  box-shadow: 0 8rpx 40rpx rgba(0, 0, 0, 0.18);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20rpx 24rpx;
  background: #ffffff;
}
.header-left {
  display: flex;
  align-items: center;
}
.panel-title {
  font-size: 30rpx;
  font-weight: bold;
  color: #303133;
}
.badge {
  margin-left: 12rpx;
  font-size: 20rpx;
  color: #409eff;
  background: #ecf5ff;
  padding: 2rpx 12rpx;
  border-radius: 20rpx;
}
.badge-warn {
  color: #e6a23c;
  background: #fdf6ec;
}
.panel-close {
  font-size: 44rpx;
  color: #909399;
  line-height: 44rpx;
}
.panel-body {
  height: 560rpx;
  box-sizing: border-box;
  padding: 16rpx;
}
.msg-row {
  display: flex;
  margin-bottom: 16rpx;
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
  padding: 16rpx;
}
.msg-user .bubble {
  background: #fa436a;
}
.msg-user .bubble-text {
  color: #ffffff;
}
.bubble-text {
  font-size: 26rpx;
  color: #303133;
  line-height: 38rpx;
}
.item-list {
  margin-top: 12rpx;
}
.degraded-tip {
  display: block;
  margin-top: 8rpx;
  font-size: 20rpx;
  color: #e6a23c;
}
.quick-row {
  display: flex;
  flex-wrap: wrap;
  padding: 8rpx 16rpx;
  background: #ffffff;
}
.quick-chip {
  font-size: 22rpx;
  color: #606266;
  border: 1rpx solid #dcdfe6;
  border-radius: 24rpx;
  padding: 4rpx 16rpx;
  margin: 6rpx 8rpx 6rpx 0;
}
.panel-footer {
  display: flex;
  align-items: center;
  padding: 12rpx 16rpx;
  background: #ffffff;
}
.chat-input {
  flex: 1;
  height: 64rpx;
  background: #f2f3f5;
  border-radius: 32rpx;
  padding: 0 20rpx;
  font-size: 26rpx;
}
.send-btn {
  margin: 0 0 0 12rpx;
  background: #fa436a;
  color: #ffffff;
  border-radius: 32rpx;
  font-size: 24rpx;
}
.panel-links {
  display: flex;
  justify-content: space-around;
  padding: 12rpx 8rpx;
  background: #ffffff;
  border-top: 1rpx solid #f2f3f5;
}
.link {
  font-size: 22rpx;
  color: #409eff;
}
</style>
