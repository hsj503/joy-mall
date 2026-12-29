<template>
  <view class="uni-numbox" @click.stop>
    <button
      class="uni-numbox-minus"
      aria-label="减少数量"
      :disabled="disabled || isMin || current <= min"
      @click="change(current - step)"
    >
      <JoyIcon name="minus" :size="14" />
    </button>
    <input
      :key="inputKey"
      class="uni-numbox-value"
      type="number"
      :disabled="disabled"
      :value="String(current)"
      @blur="onBlur"
    />
    <button
      class="uni-numbox-plus"
      aria-label="增加数量"
      :disabled="disabled || isMax || current >= max"
      @click="change(current + step)"
    >
      <JoyIcon name="plus" :size="14" />
    </button>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import JoyIcon from '@/components/JoyIcon.vue'

const props = withDefaults(
  defineProps<{
    isMax?: boolean
    isMin?: boolean
    index?: number
    value?: number
    min?: number
    max?: number
    step?: number
    disabled?: boolean
  }>(),
  { min: -Infinity, max: Infinity, step: 1, index: 0, value: 0 },
)

const emit = defineEmits<{
  eventChange: [{ number: number; index: number }]
}>()
const current = computed(() => Number(props.value))
const inputKey = ref(0)

const change = (raw: number) => {
  if (props.disabled || !Number.isFinite(raw)) return
  const precision = String(props.step).split('.')[1]?.length || 0
  const number = Math.min(props.max, Math.max(props.min, Number(raw.toFixed(precision))))
  if (number !== current.value) emit('eventChange', { number, index: props.index })
}

// 数量以服务器确认值为准，输入为空、越界或请求失败时恢复显示。
const onBlur = (event: { detail: { value: string } }) => {
  if (event.detail.value.trim()) change(Number(event.detail.value))
  inputKey.value++
}
</script>

<style scoped>
.uni-numbox {
  display: inline-flex;
  align-items: center;
  background: #f5f6f8;
  border-radius: 20px;
  padding: 2px;
  color: #181a27;
}
.uni-numbox-minus,
.uni-numbox-plus {
  background: white;
  border-radius: 50%;
  width: 28px;
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  box-shadow: 0 1px 3px #181a2710;
}
.uni-numbox-minus[disabled],
.uni-numbox-plus[disabled] {
  opacity: 0.4;
}
.uni-numbox-value {
  width: 30px;
  height: 28px;
  font-size: 14px;
  font-weight: 600;
  text-align: center;
}
</style>
