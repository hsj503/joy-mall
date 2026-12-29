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
import { ElMessage, ElMessageBox } from 'element-plus'
import { generateAiCopyAPI } from '@/apis/aiCopy'
import type { AiCopyRequest, AiCopyResponse } from '@/types/aiCopy'

const props = defineProps<{
  skuId: number
  type: AiCopyRequest['type']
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
    const { skuId, type } = props
    const res = await generateAiCopyAPI({ skuId, type })
    if (props.skuId !== skuId) return
    const data = res.data as AiCopyResponse
    if (data?.degraded) {
      ElMessage.warning('AI 暂时不可用，原有内容已保留')
    } else if (data?.text?.trim()) {
      const accepted = await ElMessageBox.confirm(data.text, props.label + '预览', {
        confirmButtonText: '填入当前字段',
        cancelButtonText: '保留原文',
        dangerouslyUseHTMLString: false,
      }).then(() => true, () => false)
      if (accepted && props.skuId === skuId) emit('generated', data.text.trim())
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
