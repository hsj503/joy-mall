<template>
  <div class="app-container">
    <el-form :inline="true" class="filter-bar">
      <el-form-item>
        <el-button type="primary" @click="loadData">刷新对账</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="report.items" border style="width: 100%">
      <el-table-column prop="activityId" label="活动ID" width="100" />
      <el-table-column prop="skuId" label="SKU" width="120" />
      <el-table-column prop="configuredStock" label="配置库存" width="100" />
      <el-table-column prop="validOrderCount" label="有效订单" width="100" />
      <el-table-column prop="expectedStock" label="期望库存" width="100" />
      <el-table-column prop="redisStock" label="Redis库存" width="100" />
      <el-table-column prop="diff" label="差异" width="80">
        <template #default="scope">
          <span :style="{ color: scope.row.diff !== null && scope.row.diff !== 0 ? 'red' : '' }">
            {{ scope.row.diff ?? 'N/A' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="120">
        <template #default="scope">
          <el-tag v-if="scope.row.type === 'OK'" type="success">OK</el-tag>
          <el-tag v-else-if="scope.row.type === 'OVERSOLD'" type="danger">超卖</el-tag>
          <el-tag v-else-if="scope.row.type === 'UNDERSOLD'" type="warning">少卖</el-tag>
          <el-tag v-else type="info">未预热</el-tag>
        </template>
      </el-table-column>
    </el-table>

    <div class="summary">
      <span>检查时间: {{ formatTime(report.checkedAt) }}</span>
      <span>活动总数: {{ report.totalActivities }}</span>
      <span>异常数: {{ report.abnormalCount }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getReconcileReportAPI } from '@/apis/reconcile'
import type { ReconcileReport } from '@/types/reconcile'

const loading = ref(false)
const report = reactive<ReconcileReport>({
  checkedAt: '',
  totalActivities: 0,
  abnormalCount: 0,
  items: [],
})

const formatTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '')

const loadData = async () => {
  loading.value = true
  try {
    const res = await getReconcileReportAPI()
    Object.assign(report, res.data || {})
  } catch (e) {
    console.error('加载对账报告失败', e)
    ElMessage.error('加载对账报告失败')
  } finally {
    loading.value = false
  }
}

onMounted(loadData)
</script>

<style scoped>
.filter-bar {
  margin-bottom: 16px;
}
.summary {
  margin-top: 16px;
  display: flex;
  gap: 24px;
  color: #606266;
}
</style>
