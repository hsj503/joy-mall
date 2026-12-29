<template>
  <view class="cart-page">
    <view class="cart-shell">
      <view class="cart-heading">购物车</view>
      <view v-if="loading" class="empty">正在加载购物车…</view>
      <view v-else-if="loadFailed" class="empty">
        <text class="empty-title">暂时无法加载购物车</text>
        <button class="primary" @click="loadData">重新加载</button>
      </view>
      <view v-else-if="!hasLogin || !cartList.length" class="empty">
        <view class="illustration">
          <view class="bag"><JoyIcon name="bag" :size="56" color="#f63461" /></view>
          <view class="spark"><JoyIcon name="sparkle" :size="26" color="#f63461" /></view>
        </view>
        <text class="empty-title">{{ hasLogin ? '购物车还是空的' : '登录后查看购物车' }}</text>
        <text class="sub">{{
          hasLogin ? '去挑一挑喜欢的数码好物吧' : '在不同设备上继续选购喜欢的商品'
        }}</text>
        <navigator v-if="hasLogin" class="primary" url="/pages/index/index" open-type="switchTab"
          >去逛逛</navigator
        >
        <navigator v-else class="primary" url="/pages/public/login">去登录</navigator>
        <navigator v-if="!hasLogin" class="continue" url="/pages/index/index" open-type="switchTab"
          >先去逛逛</navigator
        >
      </view>
      <view v-else class="cart-body">
        <view class="cart-list">
          <view class="list-head">
            <text>全部商品 · {{ cartList.length }}</text>
            <button class="clear-btn" :disabled="busy" @click="handleClearCart">清空购物车</button>
          </view>
          <view v-for="(item, index) in cartList" :key="item.id" class="cart-item">
            <button
              class="check-hit"
              :aria-label="item.checked ? '取消选择' : '选择商品'"
              @click="item.checked = !item.checked"
            >
              <view class="checkbox" :class="{ checked: item.checked }">
                <JoyIcon v-if="item.checked" name="check" :size="13" color="#fff" />
              </view>
            </button>
            <navigator class="image-wrapper" :url="'/pages/product/product?id=' + item.productId">
              <image
                :src="item.productPic"
                mode="aspectFit"
                @error="item.productPic = '/static/errorImage.jpg'"
              />
            </navigator>
            <view class="item-right">
              <navigator :url="'/pages/product/product?id=' + item.productId">
                <text class="title ellipsis">{{ item.productName }}</text>
                <text class="attr">{{ item.spDataStr }}</text>
              </navigator>
              <view class="controls">
                <text class="price">¥{{ item.price }}</text>
                <uni-number-box
                  :min="1"
                  :max="100"
                  :value="item.quantity"
                  :index="index"
                  :disabled="busy"
                  @eventChange="handleNumberChange"
                />
              </view>
            </view>
            <button
              class="del-btn"
              aria-label="移除商品"
              :disabled="busy"
              @click="handleDeleteCartItem(item)"
            >
              <JoyIcon name="trash" :size="17" color="#767b8c" />
            </button>
          </view>
        </view>
        <view class="action-section">
          <text class="summary-heading">结算明细</text>
          <button class="select-all" @click="handleCheckAll">
            <view class="checkbox" :class="{ checked: allChecked }">
              <JoyIcon v-if="allChecked" name="check" :size="13" color="#fff" /> </view
            >全选
          </button>
          <view class="total-box">
            <text>合计</text><text class="price">¥{{ totalPrice }}</text>
          </view>
          <button
            class="primary confirm-btn"
            :disabled="!selected.length || busy"
            @click="handleCreateOrder"
          >
            去结算{{ quantity ? ' (' + quantity + ')' : '' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useMemberStore } from '@/stores/member'
import { getCartListAPI, deleteCartAPI, updateCartQuantityAPI, clearCartAPI } from '@/apis/cart'
import type { CartItem } from '@/types/cart'
import uniNumberBox from '@/components/uni-number-box.vue'
import JoyIcon from '@/components/JoyIcon.vue'

const member = useMemberStore()
const hasLogin = computed(() => !!member.memberInfo)
const cartList = ref<CartItem[]>([])
const selected = computed(() => cartList.value.filter((item) => item.checked))
const allChecked = computed(() => selected.value.length === cartList.value.length)
const quantity = computed(() =>
  selected.value.reduce((sum, item) => sum + Number(item.quantity), 0),
)
const totalPrice = computed(() =>
  Number(selected.value.reduce((sum, item) => sum + item.price * item.quantity, 0).toFixed(2)),
)
const loading = ref(false)
const loadFailed = ref(false)
const busy = ref(false)

const formatSpecs = (raw: string) => {
  try {
    return JSON.parse(raw)
      .map((attr: { value: string }) => attr.value)
      .join(' / ')
  } catch {
    return raw || ''
  }
}

let requestId = 0
const loadData = async () => {
  const id = ++requestId
  loading.value = hasLogin.value
  loadFailed.value = false
  cartList.value = []
  if (!hasLogin.value) return
  try {
    const res = await getCartListAPI()
    if (id !== requestId) return
    cartList.value = (res.data || []).map((item) => ({
      ...item,
      checked: true,
      spDataStr: formatSpecs(item.productAttr),
    }))
  } catch {
    if (id === requestId) loadFailed.value = true
  } finally {
    if (id === requestId) loading.value = false
  }
}
onShow(() => {
  void loadData()
})

const handleCheckAll = () => {
  const checked = !allChecked.value
  cartList.value.forEach((item) => {
    item.checked = checked
  })
}

const handleNumberChange = async (data: { number: number; index: number }) => {
  const item = cartList.value[data.index]
  if (!item || busy.value) return
  busy.value = true
  try {
    await updateCartQuantityAPI({ id: item.id, quantity: data.number })
    item.quantity = data.number
  } catch {
    uni.showToast({ title: '数量更新失败，请重试', icon: 'none' })
  } finally {
    busy.value = false
  }
}

const confirmRemoval = (item?: CartItem) => {
  if (busy.value) return
  uni.showModal({
    title: item ? '移除这件商品？' : '清空购物车？',
    content: item?.productName || '购物车内的全部商品都会被移除。',
    confirmText: item ? '移除' : '清空',
    confirmColor: '#f63461',
    success: async (result) => {
      if (!result.confirm || busy.value) return
      busy.value = true
      try {
        if (item) {
          await deleteCartAPI({ ids: item.id })
          cartList.value = cartList.value.filter((row) => row.id !== item.id)
        } else {
          await clearCartAPI()
          cartList.value = []
        }
      } catch {
        uni.showToast({ title: '操作失败，请重试', icon: 'none' })
      } finally {
        busy.value = false
      }
    },
  })
}
const handleDeleteCartItem = (item: CartItem) => confirmRemoval(item)
const handleClearCart = () => confirmRemoval()
const handleCreateOrder = () => {
  if (busy.value || !selected.value.length) return
  const cartIds = selected.value.map((item) => item.id)
  uni.navigateTo({ url: '/pages/order/createOrder?cartIds=' + JSON.stringify(cartIds) })
}
</script>

<style lang="scss" scoped>
.cart-page {
  background: #f5f6f8;
  min-height: calc(100vh - var(--window-top, 0px) - var(--window-bottom, 0px));
  color: #181a27;
  padding: 16px 16px calc(96px + env(safe-area-inset-bottom));
  font-size: 14px;
}
.cart-shell {
  max-width: 1200px;
  margin: auto;
}
.cart-heading,
.summary-heading {
  display: none;
}
button {
  font-size: inherit;
  background: none;
  color: inherit;
  padding: 0;
  margin: 0;
  line-height: 1.5;
}
.empty,
.cart-list {
  border-radius: 18px;
  background: white;
}
.empty {
  min-height: 55vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 32px 16px;
}
.illustration {
  position: relative;
  width: 138px;
  height: 138px;
  border-radius: 50%;
  background: linear-gradient(155deg, #ffecf2, #fff8fa);
  display: grid;
  place-items: center;
  margin-bottom: 26px;
}
.bag {
  padding: 14px;
  background: white;
  border-radius: 24px;
  box-shadow: 0 10px 22px #ed2b561a;
  transform: rotate(-9deg);
}
.spark {
  position: absolute;
  right: 0;
  top: 5px;
}
.empty-title {
  font-weight: 700;
  font-size: 21px;
}
.sub {
  color: #727686;
  margin-top: 9px;
  font-size: 13px;
}
.continue {
  margin-top: 20px;
  color: #727686;
}
.primary {
  background: #f63461;
  color: white;
  padding: 0 20px;
  font-size: 15px;
  line-height: 46px;
  font-weight: 600;
  border-radius: 40px;
}
.primary[disabled] {
  background: #ecc0c9;
  color: white;
}
.empty .primary {
  margin-top: 28px;
  min-width: 160px;
}
.list-head,
.cart-item,
.controls,
.select-all,
.action-section,
.total-box {
  display: flex;
  align-items: center;
}
.list-head,
.controls {
  justify-content: space-between;
}
.list-head {
  padding: 16px;
  font-weight: 700;
  font-size: 16px;
}
.clear-btn {
  color: #727686;
  font-weight: 400;
  font-size: 13px;
  padding: 4px;
}
.cart-item {
  position: relative;
  gap: 10px;
  border-top: 1px solid #eff0f4;
  padding: 18px 14px 18px 6px;
}
.check-hit {
  width: 32px;
  height: 40px;
  flex: none;
  display: grid;
  place-items: center;
  margin-right: -7px;
}
.checkbox {
  width: 19px;
  height: 19px;
  border-radius: 50%;
  border: 1px solid #cbd0db;
  display: grid;
  place-items: center;
  flex: none;
}
.checked {
  background: #f63461;
  border-color: #f63461;
}
.image-wrapper {
  width: clamp(68px, 21vw, 110px);
  height: clamp(78px, 23vw, 110px);
  flex: none;
  background: #f7f8fa;
  border-radius: 12px;
}
.image-wrapper image {
  width: 100%;
  height: 100%;
  mix-blend-mode: multiply;
}
.item-right {
  min-width: 0;
  flex: 1;
}
.title {
  font-size: 14px;
  line-height: 1.45;
  font-weight: 600;
  margin-right: 24px;
}
.attr {
  color: #727686;
  display: block;
  margin-top: 6px;
  font-size: 12px;
}
.del-btn {
  position: absolute;
  top: 11px;
  right: 6px;
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
}
.controls {
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 12px;
}
.price {
  font-size: 17px;
  font-weight: 700;
  color: #f63461;
}
.action-section {
  position: fixed;
  bottom: var(--window-bottom, 0px);
  left: 0;
  right: 0;
  padding: 10px 16px calc(10px + env(safe-area-inset-bottom));
  background: white;
  box-shadow: 0 -4px 20px #181a2708;
  gap: 12px;
  z-index: 8;
}
.select-all {
  gap: 6px;
  font-size: 13px;
}
.total-box {
  gap: 5px;
  margin-left: auto;
  font-size: 13px;
  flex-wrap: wrap;
  justify-content: flex-end;
}
.total-box .price {
  font-size: 20px;
}
@media (max-width: 365px) {
  .action-section {
    gap: 8px;
    padding-inline: 11px;
  }
  .confirm-btn {
    padding: 0 12px;
    font-size: 14px;
  }
  .total-box .price {
    font-size: 16px;
  }
  .cart-item {
    gap: 6px;
  }
}
@media (min-width: 900px) {
  .cart-page {
    padding: 42px 32px 80px;
    min-height: calc(100vh - var(--joy-top, 0px));
  }
  .cart-heading {
    display: block;
    font-size: 30px;
    font-weight: 700;
    margin-bottom: 26px;
  }
  .cart-body {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 320px;
    align-items: start;
    gap: 24px;
  }
  .cart-list {
    padding: 0 26px;
  }
  .list-head {
    font-size: 18px;
    padding: 21px 0;
  }
  .cart-item {
    padding: 26px 0;
    gap: 20px;
  }
  .del-btn {
    right: 0;
    top: 21px;
  }
  .title {
    font-size: 17px;
  }
  .attr {
    font-size: 14px;
  }
  .price {
    font-size: 20px;
  }
  .controls {
    margin-top: 20px;
  }
  .action-section {
    position: sticky;
    top: calc(var(--joy-top, 0px) + 24px);
    bottom: auto;
    flex-direction: column;
    align-items: stretch;
    box-shadow: none;
    padding: 26px;
    border-radius: 18px;
    gap: 21px;
  }
  .summary-heading {
    display: block;
    font-size: 18px;
    font-weight: 700;
  }
  .select-all {
    width: fit-content;
  }
  .total-box {
    margin: 0;
    justify-content: space-between;
    border-top: 1px solid #eff0f4;
    padding-top: 22px;
    font-size: 15px;
  }
  .total-box .price {
    font-size: 24px;
  }
}
</style>
