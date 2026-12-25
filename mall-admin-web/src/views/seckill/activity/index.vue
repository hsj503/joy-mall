<template>
  <div class="app-container">
    <el-form :inline="true" class="filter-bar">
      <el-form-item>
        <el-button type="primary" @click="handleCreate">新增活动</el-button>
      </el-form-item>
      <el-form-item>
        <el-button @click="loadData">刷新</el-button>
      </el-form-item>
      <el-form-item>
        <el-button type="warning" @click="goReconcile">对账看板</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" border style="width: 100%">
      <el-table-column prop="id" label="ID" width="80" />
      <el-table-column prop="skuId" label="SKU" width="120" />
      <el-table-column prop="seckillPrice" label="秒杀价" width="120" />
      <el-table-column prop="stock" label="库存" width="100" />
      <el-table-column label="开始时间" width="180">
        <template #default="scope">{{ formatTime(scope.row.startTime) }}</template>
      </el-table-column>
      <el-table-column label="结束时间" width="180">
        <template #default="scope">{{ formatTime(scope.row.endTime) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="scope">{{ statusText(scope.row.status) }}</template>
      </el-table-column>
      <el-table-column label="操作" min-width="180">
        <template #default="scope">
          <el-button link type="primary" @click="handleEdit(scope.row)">编辑</el-button>
          <el-button
            link
            type="success"
            :disabled="scope.row.status === 1"
            @click="handleOnline(scope.row)"
          >
            上架预热
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="SKU" prop="skuId">
          <el-input-number v-model="form.skuId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="秒杀价" prop="seckillPrice">
          <el-input-number v-model="form.seckillPrice" :min="0.01" :precision="2" style="width: 100%" />
        </el-form-item>
        <el-form-item label="库存" prop="stock">
          <el-input-number v-model="form.stock" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="开始时间" prop="startTime">
          <el-date-picker
            v-model="form.startTime"
            type="datetime"
            placeholder="选择开始时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="结束时间" prop="endTime">
          <el-date-picker
            v-model="form.endTime"
            type="datetime"
            placeholder="选择结束时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  createSeckillActivityAPI,
  getSeckillActivityListAPI,
  onlineSeckillActivityAPI,
  updateSeckillActivityAPI,
  type SeckillActivity,
} from '@/apis/seckill'

const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const dialogTitle = ref('新增活动')
const list = ref<SeckillActivity[]>([])
const formRef = ref()
const router = useRouter()

const goReconcile = () => {
  router.push({ name: 'seckillReconcile' })
}

const emptyForm = (): SeckillActivity => ({
  skuId: 0,
  seckillPrice: 0.01,
  stock: 1,
  startTime: '',
  endTime: '',
})
const form = reactive<SeckillActivity>(emptyForm())

const rules = {
  skuId: [{ required: true, message: '请输入SKU', trigger: 'blur' }],
  seckillPrice: [{ required: true, message: '请输入秒杀价', trigger: 'blur' }],
  stock: [{ required: true, message: '请输入库存', trigger: 'blur' }],
  startTime: [{ required: true, message: '请选择开始时间', trigger: 'change' }],
  endTime: [{ required: true, message: '请选择结束时间', trigger: 'change' }],
}

const statusText = (status?: number) => {
  if (status === 0) return '未开始'
  if (status === 1) return '进行中'
  if (status === 2) return '已结束'
  return '已下架'
}

const formatTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '')

const loadData = async () => {
  loading.value = true
  try {
    const res = await getSeckillActivityListAPI()
    list.value = res.data || []
  } catch (e) {
    console.error('加载秒杀活动失败', e)
    ElMessage.error('加载活动失败')
  } finally {
    loading.value = false
  }
}

const resetForm = (data?: SeckillActivity) => {
  Object.assign(form, data ? { ...data } : emptyForm())
}

const handleCreate = () => {
  resetForm()
  dialogTitle.value = '新增活动'
  dialogVisible.value = true
}

const handleEdit = (row: SeckillActivity) => {
  resetForm(row)
  dialogTitle.value = '编辑活动'
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid: boolean) => {
    if (!valid) return
    saving.value = true
    try {
      if (form.id) {
        await updateSeckillActivityAPI({ ...form })
        ElMessage.success('更新成功')
      } else {
        await createSeckillActivityAPI({ ...form })
        ElMessage.success('创建成功')
      }
      dialogVisible.value = false
      await loadData()
    } catch (e) {
      console.error('保存秒杀活动失败', e)
      ElMessage.error('保存失败')
    } finally {
      saving.value = false
    }
  })
}

const handleOnline = async (row: SeckillActivity) => {
  if (!row.id) return
  try {
    await onlineSeckillActivityAPI(row.id)
    ElMessage.success('上架并预热库存成功')
    await loadData()
  } catch (e) {
    console.error('上架失败', e)
    ElMessage.error('上架失败')
  }
}

onMounted(loadData)
</script>

<style scoped>
.filter-bar {
  margin-bottom: 16px;
}
</style>
