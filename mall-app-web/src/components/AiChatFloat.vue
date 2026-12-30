<template>
  <view v-if="open" class="ai-float-root" @click.self="open = false" @keyup.esc="open = false">
    <view class="float-panel" role="dialog" aria-label="AI 智能导购">
      <view class="panel-header">
        <JoyIcon name="sparkle" color="#6541cb" :size="23" />AI 智能导购
        <button aria-label="关闭" class="panel-close" @click="open = false"
          ><JoyIcon name="close" :size="20"
        /></button>
      </view>
      <JoyConversation compact @navigate="open = false" />
      <view class="panel-links">
        <button class="link" @click="go('ai/assistant')">展开对话</button>
        <button class="link" @click="go('help/index')">帮助中心</button>
        <button class="link" @click="reset">新会话</button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import JoyConversation from '@/components/JoyConversation.vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useAiChat } from '@/composables/useAiChat'
const { reset } = useAiChat()
const open = ref(false)
defineExpose({
  show: () => {
    open.value = true
  },
})
function go(path: string) {
  open.value = false
  uni.navigateTo({ url: '/pages/' + path })
}
</script>

<style scoped>
.ai-float-root {
  position: fixed;
  z-index: 997;
  inset: var(--joy-top, 0px) 0 var(--window-bottom, 0px);
  background: #15142b50;
  display: flex;
  align-items: end;
  justify-content: center;
  overscroll-behavior: contain;
}
.float-panel {
  width: min(100%, 434px);
  height: min(100%, 648px);
  background: #fff;
  border-radius: 24px 24px 0 0;
  box-shadow: 0 12px 68px #181a2726;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.panel-header,
.panel-links,
.panel-close {
  display: flex;
  align-items: center;
}
.panel-header {
  font-size: 17px;
  font-weight: 700;
  gap: 8px;
  padding: 10px 16px;
}
button {
  background: none;
  margin: 0;
  padding: 0;
  font-size: 13px;
  color: #555868;
}
.panel-close {
  width: 34px;
  height: 34px;
  background: #f5f6f8;
  justify-content: center;
  border-radius: 50%;
  margin-left: auto;
}
.panel-links {
  justify-content: space-evenly;
  padding: 0 0 10px;
}
.link:hover {
  color: #6541cb;
}
@media (min-width: 900px) {
  .ai-float-root {
    align-items: center;
    justify-content: flex-end;
    padding: 20px max(32px, calc(50vw - 600px));
  }
  .float-panel {
    border-radius: 24px;
  }
}
</style>
