<template>
  <view class="content"
    ><view class="inner">
      <view class="heading">{{ manageType === 'edit' ? '编辑收货地址' : '新增收货地址' }}</view>
      <view class="fields">
        <view class="row">
          <text class="tit">姓名</text>
          <input
            class="input"
            type="text"
            v-model="addressData.name"
            placeholder="收货人姓名"
            placeholder-class="placeholder"
          />
        </view>
        <view class="row">
          <text class="tit">手机号码</text>
          <input
            class="input"
            type="number"
            v-model="addressData.phoneNumber"
            placeholder="收货人手机号码"
            placeholder-class="placeholder"
          />
        </view>
        <view class="row">
          <text class="tit">邮政编码</text>
          <input
            class="input"
            type="number"
            v-model="addressData.postCode"
            placeholder="收货人邮政编码"
            placeholder-class="placeholder"
          />
        </view>
        <view class="row">
          <text class="tit">所在区域</text>
          <input
            class="input"
            type="text"
            v-model="addressData.prefixAddress"
            placeholder="省、市、区县"
            placeholder-class="placeholder"
          />
        </view>
        <view class="row">
          <text class="tit">详细地址</text>
          <input
            class="input"
            type="text"
            v-model="addressData.detailAddress"
            placeholder="详细地址"
            placeholder-class="placeholder"
          />
        </view>

        <view class="row default-row">
          <text class="tit">设为默认</text>
          <switch
            :checked="addressData.defaultStatus === 1"
            color="#f63461"
            @change="handleSwitchChange"
          />
        </view> </view
      ><button class="add-btn" @click="handleConfirm">保存地址</button></view
    >
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { addAddressAPI, updateAddressAPI, fetchAddressDetailAPI } from '@/apis/address'
import type { MemberReceiveAddress } from '@/types/address'

// ===== 页面数据 =====
// 操作类型（add/edit）
const manageType = ref('')
// 地址表单数据
const addressData = ref<MemberReceiveAddress>({
  name: '',
  phoneNumber: '',
  postCode: '',
  detailAddress: '',
  defaultStatus: 0,
  province: '',
  city: '',
  region: '',
  prefixAddress: '',
})

// ===== 辅助方法 =====
// 将省市区字符串解析为 province/city/region
const covertAddress = (address: string) => {
  if (address.indexOf('省') !== -1) {
    addressData.value.province = address.substr(0, address.indexOf('省') + 1)
    address = address.replace(addressData.value.province, '')
    addressData.value.city = address.substr(0, address.indexOf('市') + 1)
    address = address.replace(addressData.value.city, '')
    addressData.value.region = address.substr(0, address.indexOf('区') + 1)
  } else {
    addressData.value.province = address.substr(0, address.indexOf('市') + 1)
    address = address.replace(addressData.value.province, '')
    addressData.value.city = ''
    addressData.value.region = address.substr(0, address.indexOf('区') + 1)
  }
}

// ===== onLoad =====
// 页面加载
onLoad((option) => {
  let title = '新增收货地址'
  if (option?.type === 'edit' && option?.id) {
    title = '编辑收货地址'
    loadAddressDetail(Number(option.id))
  }
  manageType.value = option?.type || 'add'
  uni.setNavigationBarTitle({ title })
})

// 加载地址详情（编辑模式）
const loadAddressDetail = async (id: number) => {
  try {
    const res = await fetchAddressDetailAPI(id)
    addressData.value = res.data
    addressData.value.prefixAddress =
      (addressData.value.province || '') +
      (addressData.value.city || '') +
      (addressData.value.region || '')
  } catch (e) {
    console.error('加载地址详情失败', e)
  }
}

// ===== 事件处理方法 =====
// 默认地址开关切换
const handleSwitchChange = (e: UniHelper.SwitchOnChangeEvent) => {
  addressData.value.defaultStatus = e.detail.value ? 1 : 0
}

// 提交表单
const handleConfirm = async () => {
  const data = addressData.value
  if (!data.name) {
    uni.showToast({ title: '请填写收货人姓名', icon: 'none' })
    return
  }
  if (!/^1[3-9][0-9]{9}$/.test(data.phoneNumber)) {
    uni.showToast({ title: '请输入正确的手机号码', icon: 'none' })
    return
  }
  if (!data.prefixAddress) {
    uni.showToast({ title: '请输入区域', icon: 'none' })
    return
  }
  covertAddress(data.prefixAddress)
  if (!data.province) {
    uni.showToast({ title: '请输入正确的省份', icon: 'none' })
    return
  }
  if (!data.detailAddress) {
    uni.showToast({ title: '请填写详细地址信息', icon: 'none' })
    return
  }

  try {
    if (manageType.value === 'edit') {
      await updateAddressAPI(data)
      uni.showToast({ title: '地址修改成功！' })
    } else {
      await addAddressAPI(data)
      uni.showToast({ title: '地址添加成功！' })
    }
    // 刷新上一页地址列表
    const pages = getCurrentPages()
    const prevPage = pages[pages.length - 2] as any
    if (prevPage && prevPage.refreshList) {
      prevPage.refreshList(data, manageType.value)
    }
    setTimeout(() => {
      uni.navigateBack()
    }, 800)
  } catch (e) {
    console.error('保存地址失败', e)
  }
}
</script>

<style scoped lang="scss">
.content {
  min-height: calc(100vh - var(--joy-top, 0px) - var(--window-top, 0px));
  background: #f5f6f8;
  padding: 16px;
  color: #181a27;
}
.inner {
  max-width: 720px;
  margin: auto;
}
.heading {
  display: none;
  font-size: 28px;
  font-weight: 750;
  margin-bottom: 22px;
}
button {
  margin: 0;
  background: none;
  padding: 0;
  color: inherit;
  line-height: 1.5;
  font-size: 14px;
  cursor: pointer;
}
@media (min-width: 900px) {
  .content {
    padding: 36px 32px;
  }
  .heading {
    display: block;
  }
}
.fields {
  background: white;
  padding: 6px 20px;
  border-radius: 18px;
}
.row {
  display: flex;
  align-items: center;
  gap: 14px;
  min-height: 62px;
  font-size: 15px;
}
.row + .row {
  border-top: 1px solid #eff0f4;
}
.tit {
  width: 74px;
  font-weight: 600;
}
.input {
  flex: 1;
  min-width: 0;
  font-size: 15px;
}
.default-row {
  justify-content: space-between;
}
.add-btn {
  margin: 24px auto;
  background: #f63461;
  color: white;
  line-height: 48px;
  font-size: 16px;
  border-radius: 30px;
  max-width: 360px;
}
</style>
