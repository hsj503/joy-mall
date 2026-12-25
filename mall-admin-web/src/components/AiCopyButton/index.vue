<template>
  <el-button
    size="small"
    :loading="loading"
    @click="handleGenerate"
  >
    {{ label }}
  </el-button>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { generateAiCopyAPI } from '@/apis/aiCopy'
import type { AiCopyResponse } from '@/types/aiCopy'

const props = defineProps<{
  skuId: number
  type: 'title' | 'detail' | 'script'
  label: string
}>()

const emit = defineEmits<{
  (e: 'generated', text: string): void
}>()

const loading = ref(false)

const handleGenerate = async () => {
  if (!props.skuId) {
    ElMessage.warning('请先保存商品')
    return
  }
  loading.value = true
  try {
    const res = await generateAiCopyAPI({ skuId: props.skuId, type: props.type })
    const data = res.data as AiCopyResponse
    if (data?.text) {
      emit('generated', data.text)
      ElMessage.success(data.degraded ? '已生成（降级模式）' : '生成成功')
    } else {
      ElMessage.warning('未生成内容')
    }
  } catch (e) {
    console.error('AI 文案生成失败', e)
    ElMessage.error('生成失败')
  } finally {
    loading.value = false
  }
}
</script>
