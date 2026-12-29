<template>
  <view class="content"
    ><view class="inner">
      <view class="heading">{{ source === 1 ? '选择收货地址' : '收货地址' }}</view>
      <view v-if="!addressList.length" class="empty"
        ><JoyIcon name="location" color="#f63461" :size="36" />还没有收货地址</view
      >
      <view
        v-for="(item, index) in addressList"
        :key="index"
        class="list"
        @click="handleCheckAddress(item)"
      >
        <view class="wrapper">
          <view class="address-box">
            <text v-if="item.defaultStatus === 1" class="tag">默认</text>
            <text class="address">
              {{ item.province }} {{ item.city }} {{ item.region }} {{ item.detailAddress }}
            </text>
          </view>
          <view class="u-box">
            <text class="name">{{ item.name }}</text>
            <text class="mobile">{{ item.phoneNumber }}</text>
          </view>
        </view>
        <button aria-label="编辑地址" @click.stop="handleAddAddress('edit', item)"
          ><JoyIcon name="edit" :size="19"
        /></button>
        <button aria-label="删除地址" @click.stop="handleDeleteAddress(item.id)"
          ><JoyIcon name="trash" :size="19" color="#727686"
        /></button>
      </view>

      <button class="add-btn" @click="handleAddAddress('add')">新增地址</button>
    </view>
  </view></template
>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { fetchAddressListAPI, deleteAddressAPI } from '@/apis/address'
import type { MemberReceiveAddress } from '@/types/address'

// ===== 页面数据 =====
// 来源标识（1表示从订单页面进入）
const source = ref(0)
// 地址列表
const addressList = ref<MemberReceiveAddress[]>([])

// ===== loadData =====
// 加载地址列表
const loadData = async () => {
  try {
    const res = await fetchAddressListAPI()
    addressList.value = res.data
  } catch (e) {
    console.error('加载地址列表失败', e)
  }
}

// ===== onLoad =====
// 页面加载
onLoad((option) => {
  source.value = Number(option?.source) || 0
})

// ===== onShow =====
// 页面显示时刷新数据（从addressManage返回时触发）
onShow(() => {
  loadData()
})

// ===== 事件处理方法 =====
// 选择地址
const handleCheckAddress = (item: MemberReceiveAddress) => {
  if (source.value === 1) {
    // 获取上一页实例，通过 $vm 访问 Vue 组件实例
    const pages = getCurrentPages()
    const prevPage = pages[pages.length - 2] as any
    if (prevPage) {
      // H5 端：prevPage.$vm.$.exposed
      // App/小程序端：prevPage.$vm.$.exposed
      const prevVm = prevPage.$vm
      if (prevVm?.$?.exposed?.setCurrentAddress) {
        prevVm.$.exposed.setCurrentAddress(item)
      }
    }
    uni.navigateBack()
  }
}

// 新增/编辑地址
const handleAddAddress = (type: string, item?: MemberReceiveAddress) => {
  if (type === 'edit' && item) {
    uni.navigateTo({
      url: `/pages/address/addressManage?type=${type}&id=${item.id}`,
    })
  } else {
    uni.navigateTo({
      url: `/pages/address/addressManage?type=${type}`,
    })
  }
}

// 删除地址
const handleDeleteAddress = (id?: number) => {
  if (!id) return
  uni.showModal({
    title: '提示',
    content: '是否要删除该地址',
    success: async (res) => {
      if (res.confirm) {
        try {
          await deleteAddressAPI(id)
          loadData()
        } catch (e) {
          console.error('删除地址失败', e)
        }
      } else if (res.cancel) {
        console.log('用户点击取消')
      }
    },
  })
}

// 添加或修改成功后的回调（供 addressManage 页面调用）
const refreshList = () => {
  loadData()
}

// 暴露方法供其他页面调用
defineExpose({
  refreshList,
})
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
.list {
  display: flex;
  align-items: center;
  background: white;
  padding: 18px 12px 18px 20px;
  border-radius: 18px;
  margin-bottom: 14px;
}
.wrapper {
  display: flex;
  flex-direction: column-reverse;
  gap: 8px;
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.u-box {
  font-size: 16px;
  font-weight: 650;
}
.mobile {
  font-size: 14px;
  margin-left: 8px;
  font-weight: 500;
}
.address-box {
  font-size: 14px;
  color: #727686;
  line-height: 1.6;
}
.tag {
  padding: 3px 8px;
  font-size: 12px;
  background: #fff0f4;
  color: #ce1e44;
  border-radius: 10px;
  margin-right: 4px;
}
.empty {
  padding: 90px 0 25px;
  text-align: center;
  display: grid;
  place-items: center;
  gap: 16px;
}
.list button {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
}
.add-btn {
  margin: 22px auto;
  background: #f63461;
  color: white;
  line-height: 48px;
  font-size: 16px;
  border-radius: 30px;
  max-width: 360px;
}
</style>
