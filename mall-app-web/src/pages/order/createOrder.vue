<template>
  <view class="checkout">
    <view class="wrap">
      <text class="heading">确认订单</text>
      <view v-if="loading" class="notice">正在核对商品…</view>
      <view v-else-if="failed || !cartPromotionItemList.length" class="notice">
        {{ failed ? '暂时无法加载订单' : '请选择要结算的商品' }}
        <navigator open-type="switchTab" url="/pages/cart/cart">返回购物车</navigator>
      </view>
      <view v-else class="columns">
        <view>
          <navigator url="/pages/address/address?source=1" class="address-section panel">
            <view class="row">
              <view class="pin"><JoyIcon name="location" :size="23" color="#f63461" /></view>
              <view class="grow">
                <text class="strong">{{
                  currentAddress?.id ? currentAddress.name : '请选择收货地址'
                }}</text>
                <text class="phone">{{ currentAddress?.phoneNumber }}</text>
                <text v-if="currentAddress?.id" class="muted">
                  {{ currentAddress.province }} {{ currentAddress.city }}
                  {{ currentAddress.region }}
                  {{ currentAddress.detailAddress }}
                </text>
              </view>
              <JoyIcon name="chevron-right" :size="17" />
            </view>
          </navigator>
          <view class="goods-section panel">
            <view class="strong">商品清单</view>
            <view v-for="item in cartPromotionItemList" :key="item.id" class="g-item row">
              <image class="thumb" :src="item.productPic" mode="aspectFit" />
              <view class="grow">
                <text class="ellipsis">{{ item.productName }}</text>
                <text class="muted">{{ formatProductAttr(item.productAttr) }}</text>
                <text v-if="item.promotionMessage" class="muted">{{ item.promotionMessage }}</text>
                <view class="row"
                  ><text class="grow">¥{{ item.price }}</text
                  ><text>× {{ item.quantity }}</text></view
                >
              </view>
            </view>
          </view>
          <view class="panel">
            <button class="row" @click="handleToggleMask('show')">
              <text class="grow">优惠券</text>
              <text class="red">{{
                currCoupon?.name || (couponList.length ? '选择优惠券' : '暂无可用优惠券')
              }}</text>
              <JoyIcon name="chevron-right" :size="16" />
            </button>
            <view class="row"
              ><text class="grow">积分抵扣</text
              ><text class="hint">可用 {{ memberIntegration || 0 }}</text>
              <input
                class="integration"
                type="number"
                :value="String(useIntegration)"
                :disabled="submitting"
                @input="handleIntegrationInput"
              />
            </view>
            <text v-if="integrationError" class="red">{{ integrationError }}</text>
            <view class="row"
              ><text>备注</text>
              <input class="grow note" type="text" v-model="desc" placeholder="仅在本页记录" />
            </view>
          </view>
        </view>
        <view class="panel summary">
          <text class="strong">金额明细</text>
          <view class="row"
            ><text>商品合计</text><text>¥{{ calcAmount.totalAmount }}</text></view
          >
          <view class="row"
            ><text>运费</text><text>¥{{ calcAmount.freightAmount || 0 }}</text></view
          >
          <view class="row"
            ><text>活动优惠</text><text>−¥{{ calcAmount.promotionAmount || 0 }}</text></view
          >
          <view class="row"
            ><text>优惠券</text><text>−¥{{ currCoupon?.amount || 0 }}</text></view
          >
          <view class="row"
            ><text>积分抵扣</text><text>−¥{{ integrationAmount.toFixed(2) }}</text></view
          >
          <view class="footer row">
            <text>预计应付</text
            ><text class="grow price">¥{{ Number(calcAmount.payAmount || 0).toFixed(2) }}</text>
            <button
              class="submit"
              :disabled="submitting || !!integrationError"
              @click="handleSubmit"
              >{{ submitting ? '提交中…' : '提交订单' }}</button
            >
          </view>
        </view>
      </view>
    </view>
    <view class="mask" v-if="maskState" @click="handleToggleMask()">
      <view class="mask-content" @click.stop>
        <view class="row strong"
          >选择优惠券<button aria-label="关闭" @click="handleToggleMask()"
            ><JoyIcon name="close" /></button
        ></view>
        <view v-if="!couponList.length" class="muted">这笔订单暂无可用优惠券</view>
        <button
          v-for="item in couponList"
          :key="item.id"
          class="coupon-item row"
          @click="handleSelectCoupon(item)"
        >
          <view class="grow"
            >{{ item.name }}
            <text class="muted"
              >{{ formatCouponUseType(item.useType) }} · 满{{ item.minPoint }}元可用</text
            >
            <text class="muted">有效期至 {{ formatDateTime(item.endTime) }}</text>
          </view>
          <text class="price">¥{{ item.amount }}</text>
        </button>
        <button v-if="couponList.length" class="reset" @click="handleSelectCoupon(null)"
          >不使用优惠券</button
        >
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { generateConfirmOrderAPI, generateOrderAPI } from '@/apis/order'
import { formatDate } from '@/utils/date'
import type { CartPromotionItem, CalcAmount, UmsIntegrationConsumeSetting } from '@/types/order'
import type { SmsCoupon } from '@/types/coupon'
import type { MemberReceiveAddress } from '@/types/address'

// ===== 页面数据 =====
// 优惠券面板显示状态
const maskState = ref(0)
const loading = ref(false)
const failed = ref(false)
const submitting = ref(false)
// 备注
const desc = ref('')
// 优惠券列表
const couponList = ref<SmsCoupon[]>([])
// 收货地址列表
const memberReceiveAddressList = ref<MemberReceiveAddress[]>([])
// 当前收货地址
const currentAddress = ref<MemberReceiveAddress>({} as MemberReceiveAddress)
// 购物车促销商品列表
const cartPromotionItemList = ref<CartPromotionItem[]>([])
// 计算金额
const calcAmount = ref<CalcAmount>({} as CalcAmount)
// 当前选中的优惠券
const currCoupon = ref<SmsCoupon | null>(null)
// 使用积分数量
const useIntegration = ref(0)
// 积分消费设置
const integrationConsumeSetting = ref<UmsIntegrationConsumeSetting>(
  {} as UmsIntegrationConsumeSetting,
)
// 会员积分
const memberIntegration = ref(0)
// 购物车ID列表
const cartIds = ref<number[]>([])

// ===== 加载数据 =====
// 生成确认单信息
const loadData = async () => {
  try {
    loading.value = true
    failed.value = false
    const res = await generateConfirmOrderAPI(cartIds.value)
    const data = res.data
    memberReceiveAddressList.value = data.memberReceiveAddressList || []
    currentAddress.value = getDefaultAddress()
    cartPromotionItemList.value = data.cartPromotionItemList || []
    couponList.value = []
    for (const item of data.couponHistoryDetailList || []) {
      couponList.value.push(item.coupon)
    }
    calcAmount.value = data.calcAmount
    integrationConsumeSetting.value = data.integrationConsumeSetting
    memberIntegration.value = data.memberIntegration || 0
  } catch (e) {
    failed.value = true
  } finally {
    loading.value = false
  }
}

// 默认地址只在首次加载时选择，页面再次显示时保留用户已选地址。
const setCurrentAddress = (address: MemberReceiveAddress) => {
  currentAddress.value = address
}

defineExpose({
  setCurrentAddress,
})

// 页面加载时执行
onLoad((option) => {
  try {
    const ids = JSON.parse(option?.cartIds || '[]')
    if (!Array.isArray(ids) || !ids.length) return
    cartIds.value = ids.map(Number)
    void loadData()
  } catch {
    failed.value = true
  }
})

// ===== 事件处理方法 =====
// 显示/隐藏优惠券面板
const handleToggleMask = (type?: string) => {
  maskState.value = type === 'show' ? 1 : 0
}

// 提交订单
const handleSubmit = async () => {
  if (submitting.value || !cartPromotionItemList.value.length || integrationError.value) return
  if (!Number.isFinite(calcAmount.value.payAmount) || calcAmount.value.payAmount < 0) {
    uni.showToast({ title: '请核对订单金额和优惠', icon: 'none' })
    return
  }
  if (!currentAddress.value?.id) {
    uni.showToast({ title: '请先选择收货地址', icon: 'none' })
    return
  }
  submitting.value = true
  const orderParam = {
    payType: 0,
    couponId: undefined as number | undefined,
    cartIds: cartIds.value.map(Number),
    memberReceiveAddressId: currentAddress.value?.id as number | undefined,
    useIntegration: useIntegration.value,
  }
  if (currCoupon.value != null) {
    orderParam.couponId = currCoupon.value.id
  }
  try {
    const res = await generateOrderAPI(orderParam)
    const orderId = res.data.order.id
    uni.showModal({
      title: '提示',
      content: '订单创建成功，是否要立即支付？',
      confirmText: '去支付',
      cancelText: '取消',
      success: function (res) {
        if (res.confirm) {
          uni.redirectTo({
            url: `/pages/money/pay?orderId=${orderId}`,
          })
        } else if (res.cancel) {
          uni.redirectTo({
            url: '/pages/order/order?state=0',
          })
        }
      },
    })
  } catch (e) {
    submitting.value = false
    console.error('提交订单失败', e)
  }
}

// 选择优惠券
const handleSelectCoupon = (coupon: SmsCoupon | null) => {
  currCoupon.value = coupon
  calcPayAmount()
  handleToggleMask()
}

// ===== 辅助方法 =====
// 获取默认收货地址
const getDefaultAddress = () => {
  for (const item of memberReceiveAddressList.value) {
    if (item.defaultStatus === 1) {
      return item
    }
  }
  if (memberReceiveAddressList.value != null && memberReceiveAddressList.value.length > 0) {
    return memberReceiveAddressList.value[0]
  }
  return {} as MemberReceiveAddress
}

// 与 OmsPortalOrderServiceImpl.getUseIntegrationAmount 一致，按 useUnit 折算，
// 以分为单位做 HALF_EVEN 舍入，再比较商品总价的抵扣上限。
const integrationCents = computed(() => {
  const unit = integrationConsumeSetting.value?.useUnit
  if (!unit || unit < 0) return 0
  const numerator = useIntegration.value * 100
  const cents = Math.floor(numerator / unit)
  const twiceRemainder = (numerator % unit) * 2
  return twiceRemainder > unit || (twiceRemainder === unit && cents % 2 === 1) ? cents + 1 : cents
})

const integrationError = computed(() => {
  if (!useIntegration.value) return ''
  const settings = integrationConsumeSetting.value
  if (!settings?.useUnit || settings.useUnit < 0 || settings.maxPercentPerOrder == null) {
    return '当前无法使用积分，请清空积分'
  }
  if (currCoupon.value && settings.couponStatus === 0) return '积分与优惠券不能同时使用'
  if (useIntegration.value < settings.useUnit) return `至少使用 ${settings.useUnit} 积分`
  const totalCents = Math.round(calcAmount.value.totalAmount * 100)
  if (integrationCents.value * 100 > totalCents * settings.maxPercentPerOrder) {
    return `积分抵扣不能超过商品合计的 ${settings.maxPercentPerOrder}%`
  }
  return ''
})

const integrationAmount = computed(() =>
  integrationError.value ? 0 : integrationCents.value / 100,
)

// 订单创建后以服务端按商品分摊优惠算出的实付金额为准。
const calcPayAmount = () => {
  const { totalAmount, promotionAmount, freightAmount } = calcAmount.value
  const amount =
    totalAmount -
    (promotionAmount || 0) +
    (freightAmount || 0) -
    (currCoupon.value?.amount || 0) -
    integrationAmount.value
  calcAmount.value.payAmount = Math.round(amount * 100) / 100
}

// 积分输入处理
const handleIntegrationInput = (event: any) => {
  const value = Math.max(0, Math.trunc(Number(event.detail.value) || 0))
  useIntegration.value = value
  if (value > memberIntegration.value) {
    useIntegration.value = memberIntegration.value
    uni.showToast({
      title: `您的积分只有${memberIntegration.value}`,
      duration: 1000,
    })
  }
  calcPayAmount()
}

// 格式化商品属性
const formatProductAttr = (jsonAttr: string) => {
  if (!jsonAttr) return ''
  try {
    const attrArr = JSON.parse(jsonAttr)
    return attrArr.map((item: { value: string }) => item.value).join(' / ')
  } catch {
    return jsonAttr
  }
}

// 格式化日期时间
const formatDateTime = (time: string) => {
  if (time == null || time === '') {
    return 'N/A'
  }
  const date = new Date(time)
  return formatDate(date, 'yyyy-MM-dd hh:mm:ss')
}

// 格式化优惠券使用类型
const formatCouponUseType = (useType: number) => {
  if (useType === 0) {
    return '全场通用'
  } else if (useType === 1) {
    return '指定分类商品可用'
  } else if (useType === 2) {
    return '指定商品可用'
  }
  return ''
}
</script>

<style lang="scss" scoped>
.checkout {
  min-height: calc(100vh - var(--window-top, 0px));
  background: #f5f6f8;
  color: #181a27;
  padding: 16px 16px calc(94px + env(safe-area-inset-bottom));
  font-size: 14px;
  line-height: 1.6;
}
.wrap {
  max-width: 1200px;
  margin: auto;
}
.heading {
  display: none;
}
.panel {
  background: white;
  border-radius: 18px;
  margin-bottom: 14px;
  padding: 15px 18px;
}
.notice {
  text-align: center;
  color: #727686;
  padding: 26vh 0;
}
.notice navigator {
  color: #f63461;
  margin-top: 14px;
}
.strong {
  font-weight: 700;
  font-size: 17px;
}
button {
  padding: 0;
  margin: 0;
  background: none;
  font-size: inherit;
  line-height: 1.55;
  text-align: left;
}
.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 44px;
}
.grow {
  flex: 1;
  min-width: 0;
}
.g-item {
  padding-top: 16px;
}
.g-item + .g-item {
  border-top: 1px solid #eff0f4;
}
.g-item .row {
  min-height: 36px;
  font-weight: 600;
}
.thumb {
  width: 80px;
  height: 80px;
  background: #f7f8fa;
  border-radius: 14px;
}
.pin {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background: #fff0f4;
}
.phone {
  margin-left: 10px;
}
.hint,
.phone,
.muted {
  color: #727686;
  font-size: 13px;
}
.muted {
  display: block;
  margin-top: 5px;
}
.integration {
  max-width: 60px;
  background: #f5f6f8;
  border-radius: 8px;
  padding: 6px 10px;
  text-align: center;
}
.note {
  text-align: right;
  font-size: 14px;
}
.red,
.price {
  color: #f63461;
}
.price {
  font-size: 20px;
  font-weight: 700;
}
.summary > .row {
  min-height: 37px;
}
.footer {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  padding: 12px 16px calc(12px + env(safe-area-inset-bottom));
  background: #fff;
  box-shadow: 0 -4px 16px #181a2708;
}
.submit {
  border-radius: 26px;
  background: #f63461;
  padding: 0 24px;
  color: white;
  line-height: 46px;
  text-align: center;
  font-size: 15px;
  font-weight: 600;
}
.mask {
  position: fixed;
  inset: 0;
  z-index: 999;
  display: flex;
  justify-content: center;
  align-items: flex-end;
  background: #11152366;
}
.mask-content {
  background: white;
  border-radius: 22px 22px 0 0;
  padding: 20px 20px calc(30px + env(safe-area-inset-bottom));
  width: 100%;
  max-width: 540px;
  max-height: 78vh;
  overflow: auto;
  overscroll-behavior: contain;
}
.coupon-item {
  background: #fff0f4;
  padding: 14px;
  margin: 14px 0;
  border-radius: 14px;
}
.reset {
  text-align: center;
  color: #727686;
  padding: 12px;
}
@media (min-width: 900px) {
  .checkout {
    padding: 42px 32px;
    min-height: calc(100vh - var(--joy-top, 0px));
    font-size: 15px;
  }
  .heading {
    display: block;
    margin-bottom: 26px;
    font-weight: 700;
    font-size: 30px;
  }
  .columns {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 340px;
    align-items: start;
    gap: 24px;
  }
  .panel {
    padding: 24px 26px;
    margin-bottom: 20px;
  }
  .summary {
    position: sticky;
    top: calc(var(--joy-top, 0px) + 24px);
  }
  .summary > .strong {
    display: block;
    margin-bottom: 14px;
  }
  .footer {
    box-shadow: none;
    padding: 18px 0 0;
    position: static;
    flex-wrap: wrap;
    margin-top: 16px;
    border-top: 1px solid #eff0f4;
  }
  .footer .price {
    text-align: right;
    font-size: 24px;
  }
  .submit {
    width: 100%;
    margin-top: 8px;
  }
  .thumb {
    width: 110px;
    height: 110px;
  }
  .mask {
    align-items: center;
  }
  .mask-content {
    border-radius: 22px;
  }
}
</style>
