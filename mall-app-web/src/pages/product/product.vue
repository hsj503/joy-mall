<template>
  <view class="product-page">
    <view
      class="custom-navbar"
      :style="{ background: navBgColor, paddingTop: statusBarHeight + 'px' }"
    >
      <button class="nav-back" aria-label="返回" @click="handleGoBack"
        ><JoyIcon name="back" :size="20"
      /></button>
      <text :style="{ opacity: navTitleOpacity }">商品详情</text>
    </view>
    <view v-if="unavailable" class="not-found"
      >这件商品暂时无法查看
      <navigator open-type="switchTab" url="/pages/index/index">返回首页</navigator>
    </view>
    <view v-else-if="!product.id" class="not-found">正在加载商品…</view>
    <view v-else class="product-shell">
      <view class="crumb">
        <navigator open-type="switchTab" url="/pages/index/index">首页</navigator>
        <JoyIcon name="chevron-right" :size="14" />
        <text>{{ product.productCategoryName }}</text>
        <JoyIcon name="chevron-right" :size="14" />
        <text class="clamp">{{ product.name }}</text>
      </view>
      <view class="buy-panel">
        <view class="carousel">
          <swiper :indicator-dots="imgList.length > 1" circular indicator-active-color="#f63461">
            <swiper-item v-for="(item, index) in imgList" :key="index">
              <image :src="item" mode="aspectFit" />
            </swiper-item>
          </swiper>
        </view>
        <view class="buy-info">
          <view class="introduce-section">
            <button v-if="brand?.id" class="brand-box" @click="handleNavToBrandDetail">
              {{ brand.name }}<JoyIcon name="chevron-right" :size="14" />
            </button>
            <text class="title">{{ product.name }}</text>
            <text class="subtitle">{{ product.subTitle }}</text>
            <view class="price-box">
              <text class="price">¥{{ product.price }}</text>
              <text v-if="product.originalPrice > product.price" class="m-price"
                >¥{{ product.originalPrice }}</text
              >
              <text class="count">库存 {{ product.stock }} 件</text>
            </view>
          </view>
          <view class="c-list">
            <button v-if="specList.length" class="c-row" @click="handleToggleSpec">
              <text class="label">已选规格</text>
              <text class="con">{{ selectedLabel || '请选择' }}</text
              ><JoyIcon name="chevron-right" :size="16" />
            </button>
            <button class="c-row" @click="handleToggleAttr">
              <text class="label">商品参数</text>
              <text class="con">查看参数</text><JoyIcon name="chevron-right" :size="16" />
            </button>
            <button class="c-row" @click="handleToggleCoupon('show')">
              <text class="label">优惠券</text>
              <text class="con red">查看可领优惠</text><JoyIcon name="chevron-right" :size="16" />
            </button>
            <view v-if="product.promotionType && promotionTipList.length" class="c-row">
              <text class="label">促销活动</text
              ><text class="con">{{ promotionTipList.join(' · ') }}</text>
            </view>
            <view v-if="serviceList.length" class="c-row">
              <text class="label">服务</text><text class="con">{{ serviceList.join(' · ') }}</text>
            </view>
          </view>
          <view class="page-bottom">
            <navigator url="/pages/index/index" open-type="switchTab" class="p-b-btn">
              <JoyIcon name="home" :size="21" />首页
            </navigator>
            <navigator url="/pages/cart/cart" open-type="switchTab" class="p-b-btn">
              <JoyIcon name="cart" :size="21" />购物车
            </navigator>
            <button class="p-b-btn" :class="{ active: favorite }" @click="handleToggleFavorite">
              <JoyIcon name="heart" :size="21" :color="favorite ? '#f63461' : '#181a27'" />{{
                favorite ? '已收藏' : '收藏'
              }}
            </button>
            <view class="action-btn-group">
              <button
                class="action-btn add-cart-btn"
                :disabled="adding || product.stock <= 0"
                @click="handleAddToCart()"
                >加入购物车</button
              >
              <button
                class="action-btn buy-now-btn"
                :disabled="adding || product.stock <= 0"
                @click="handleAddToCart(true)"
                >{{ product.stock > 0 ? '加购并前往结算' : '暂时缺货' }}</button
              >
            </view>
          </view>
        </view>
      </view>
      <view v-if="desc" class="detail-desc">
        <text class="detail-heading">商品详情</text>
        <rich-text :nodes="desc" />
      </view>
    </view>
    <!-- 规格-模态层弹窗 -->
    <view class="popup spec" :class="specClass" @click="handleToggleSpec">
      <view class="mask"></view>
      <view class="layer attr-content" @click.stop>
        <view class="sheet-heading"
          >选择规格<button @click="handleToggleSpec"><JoyIcon name="close" :size="18" /></button
        ></view>
        <view class="a-t">
          <image :src="product.pic"></image>
          <view class="right">
            <text class="price">¥{{ product.price }}</text>
            <text class="stock">库存：{{ product.stock }}件</text>
            <view class="selected">
              已选：
              <text class="selected-text" v-for="(sItem, sIndex) in specSelected" :key="sIndex">
                {{ sItem.name }}
              </text>
            </view>
          </view>
        </view>
        <view v-for="(item, index) in specList" :key="index" class="attr-list">
          <text>{{ item.name }}</text>
          <view class="item-list">
            <template v-for="(childItem, childIndex) in specChildList" :key="childIndex">
              <text
                v-if="childItem.pid === item.id"
                class="tit"
                :class="{ selected: childItem.selected }"
                @click="handleSelectSpec(childIndex, childItem.pid)"
              >
                {{ childItem.name }}
              </text>
            </template>
          </view>
        </view>
        <button class="btn" @click="handleToggleSpec">完成</button>
      </view>
    </view>

    <!-- 属性-模态层弹窗 -->
    <view class="popup attributes" :class="attrClass" @click="handleToggleAttr">
      <view class="mask"></view>
      <view class="layer attr-content no-padding" @click.stop>
        <view class="sheet-heading"
          >商品参数<button @click="handleToggleAttr"><JoyIcon name="close" :size="18" /></button
        ></view>
        <view class="c-list">
          <view v-for="item in attrList" class="c-row b-b" :key="item.key">
            <text class="tit">{{ item.key }}</text>
            <view class="con">
              <text class="con t-r">{{ item.value }}</text>
            </view>
          </view>
        </view>
      </view>
    </view>

    <!-- 优惠券面板 -->
    <view
      class="mask"
      :class="couponState === 0 ? 'none' : couponState === 1 ? 'show' : ''"
      @click="handleToggleCoupon()"
    >
      <view class="mask-content" @click.stop>
        <view class="sheet-heading"
          >可领取的优惠券<button @click="handleToggleCoupon()"
            ><JoyIcon name="close" :size="18" /></button
        ></view>
        <view
          class="coupon-item"
          v-for="(item, index) in couponList"
          :key="index"
          @click="handleAddCoupon(item)"
        >
          <view class="con">
            <view class="left">
              <text class="title">{{ item.name }}</text>
              <text class="time">有效期至{{ formatDateTime(item.endTime) }}</text>
            </view>
            <view class="right">
              <text class="price">{{ item.amount }}</text>
              <text>满{{ item.minPoint }}可用</text>
            </view>
            <view class="circle l"></view>
            <view class="circle r"></view>
          </view>
          <text class="tips">{{ formatCouponUseType(item.useType) }}</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import JoyIcon from '@/components/JoyIcon.vue'
import { ref, computed } from 'vue'
import { onLoad, onPageScroll } from '@dcloudio/uni-app'
import { getProductDetailAPI } from '@/apis/product'
import { addCartAPI } from '@/apis/cart'
import { getProductCouponListAPI, addMemberCouponAPI } from '@/apis/coupon'
import { createReadHistoryAPI } from '@/apis/memberReadHistory'
import {
  createProductCollectionAPI,
  deleteProductCollectionAPI,
  getProductCollectionDetailAPI,
} from '@/apis/memberProductCollection'
import { useMemberStore } from '@/stores/member'
import type {
  PmsProduct,
  PmsProductAttribute,
  PmsProductAttributeValue,
  PmsSkuStock,
  PmsProductFullReduction,
  PmsProductLadder,
  SpecOption,
  ServiceItem,
} from '@/types/product'
import type { PmsBrand } from '@/types/brand'
import type { SmsCoupon } from '@/types/coupon'
import { formatDate } from '@/utils/date'

// ===== 导航栏相关 =====
const statusBarHeight = ref(0)
const scrollY = ref(0)

// 导航栏背景色：初始透明，滚动超过一定距离后渐变为白色
const navBgColor = computed(() => {
  const opacity = Math.min(scrollY.value / 200, 1)
  return `rgba(255, 255, 255, ${opacity})`
})

// 导航栏标题透明度：滚动超过一定距离后显示
const navTitleOpacity = computed(() => {
  return Math.min(scrollY.value / 200, 1)
})

const selectedLabel = computed(() => specSelected.value.map((s) => s.name).join(' / '))
const adding = ref(false)
const unavailable = ref(false)

// ===== 常量 =====

// 默认服务列表
const defaultServiceList: ServiceItem[] = [
  { id: 1, name: '无忧退货' },
  { id: 2, name: '快速退款' },
  { id: 3, name: '免费包邮' },
]

// ===== 状态变量 =====

// 弹窗状态
const specClass = ref<'none' | 'show' | 'hide'>('none')
const attrClass = ref<'none' | 'show' | 'hide'>('none')
const couponState = ref(0)

// 商品数据
const product = ref<PmsProduct>({} as PmsProduct)
const brand = ref<PmsBrand>({} as PmsBrand)
const imgList = ref<string[]>([])
const desc = ref('')

// 规格相关
const specList = ref<PmsProductAttribute[]>([])
const specChildList = ref<SpecOption[]>([])
const specSelected = ref<SpecOption[]>([])
const skuStockList = ref<PmsSkuStock[]>([])

// 属性、促销、服务
const attrList = ref<{ key: string; value: string }[]>([])
const promotionTipList = ref<string[]>([])
const serviceList = ref<string[]>([])

// 优惠券
const couponList = ref<SmsCoupon[]>([])

// 格式化时间（保留到秒）
const formatDateTime = (time: string | null | undefined): string => {
  if (!time) return 'N/A'
  const date = new Date(time)
  if (isNaN(date.getTime())) return 'N/A'
  return formatDate(date, 'yyyy-MM-dd hh:mm:ss')
}

// 格式化优惠券使用类型
const formatCouponUseType = (useType: number): string => {
  if (useType === 0) return '全场通用'
  if (useType === 1) return '指定分类商品可用'
  if (useType === 2) return '指定商品可用'
  return ''
}

// 收藏状态
const favorite = ref(false)

// 会员状态
const memberStore = useMemberStore()

// ===== 数据加载 =====

// 加载商品详情数据
const loadData = async (id: number, selectSpec = false) => {
  if (!id) {
    unavailable.value = true
    return
  }

  try {
    const res = await getProductDetailAPI(id)
    if (res.data?.product) {
      const data = res.data
      product.value = data.product
      skuStockList.value = data.skuStockList
      brand.value = data.brand

      // 初始化原价（如果不存在）
      if (!product.value.originalPrice) {
        product.value.originalPrice = product.value.price
      }

      initImgList()
      initServiceList()
      initSpecList(data)
      if (selectSpec && specChildList.value.length) handleToggleSpec()
      initAttrList(data)
      initPromotionTipList(data)
      initProductDesc()
      saveReadHistory()
      initProductCollection()
    } else unavailable.value = true
  } catch (error) {
    unavailable.value = true
    console.error('加载商品详情失败:', error)
  }
}

// ===== onLoad =====

// 页面加载
onLoad((options) => {
  // 获取状态栏高度
  const systemInfo = uni.getSystemInfoSync()
  statusBarHeight.value = systemInfo.statusBarHeight || 0

  const id = options?.id ? Number(options.id) : 0
  loadData(id, options?.selectSpec === '1')
})

// 监听页面滚动
onPageScroll((e: { scrollTop: number }) => {
  scrollY.value = e.scrollTop
})

// ===== 初始化方法 =====

// 初始化轮播图列表
const initImgList = () => {
  const tempPics = product.value.albumPics?.split(',') || []
  tempPics.unshift(product.value.pic)
  for (const item of tempPics) {
    if (item != null && item !== '') {
      imgList.value.push(item)
    }
  }
}

// 初始化服务列表
const initServiceList = () => {
  const serviceIds = product.value.serviceIds || ''
  for (const item of defaultServiceList) {
    if (serviceIds.indexOf(String(item.id)) !== -1) {
      serviceList.value.push(item.name)
    }
  }
}

// 初始化商品规格
const initSpecList = (data: any) => {
  const { productAttributeList, productAttributeValueList } = data

  for (const item of productAttributeList) {
    if (item.type === 0) {
      // 规格属性
      specList.value.push({
        id: item.id,
        name: item.name,
        type: item.type,
        handAddStatus: item.handAddStatus,
        inputList: item.inputList,
        productAttributeCategoryId: item.productAttributeCategoryId,
        searchType: item.searchType,
        selectType: item.selectType,
        relatedStatus: item.relatedStatus,
        sort: item.sort,
      })

      if (item.handAddStatus === 1) {
        // 支持手动新增
        const filterValueList = productAttributeValueList.filter(
          (v: PmsProductAttributeValue) => v.productAttributeId === item.id,
        )
        const inputList = filterValueList[0]?.value?.split(',') || []
        for (const val of inputList) {
          specChildList.value.push({ pid: item.id, pname: item.name, name: val })
        }
      } else if (item.handAddStatus === 0) {
        // 不支持手动新增
        const inputList = item.inputList?.split(',') || []
        for (const val of inputList) {
          specChildList.value.push({ pid: item.id, pname: item.name, name: val })
        }
      }
    }
  }

  // 根据SKU筛选可用规格
  const availAbleSpecSet = new Set<string>()
  for (const sku of skuStockList.value) {
    try {
      const spDataArr = JSON.parse(sku.spData)
      for (const sp of spDataArr) {
        availAbleSpecSet.add(sp.value)
      }
    } catch (e) {
      console.error('解析spData失败:', e, sku.spData)
    }
  }

  specChildList.value = specChildList.value.filter((item) => availAbleSpecSet.has(item.name))

  // 规格默认选中第一条
  specList.value.forEach((item) => {
    for (const cItem of specChildList.value) {
      if (cItem.pid === item.id) {
        cItem.selected = true
        specSelected.value.push(cItem)
        changeSpecInfo()
        break
      }
    }
  })
}

// 初始化商品参数
const initAttrList = (data: any) => {
  const { productAttributeList, productAttributeValueList } = data

  for (const item of productAttributeList) {
    if (item.type === 1) {
      // 参数属性
      const filterValueList = productAttributeValueList.filter(
        (v: PmsProductAttributeValue) => v.productAttributeId === item.id,
      )
      const value = filterValueList[0]?.value || ''
      attrList.value.push({ key: item.name, value })
    }
  }
}

// 初始化促销活动信息
const initPromotionTipList = (data: any) => {
  const promotionType = product.value.promotionType

  if (promotionType === 0) {
    promotionTipList.value.push('暂无优惠')
  } else if (promotionType === 1) {
    promotionTipList.value.push('单品优惠')
  } else if (promotionType === 2) {
    promotionTipList.value.push('会员优惠')
  } else if (promotionType === 3) {
    promotionTipList.value.push('多买优惠')
    for (const item of data.productLadderList || []) {
      promotionTipList.value.push(`满${item.count}件打${item.discount * 10}折`)
    }
  } else if (promotionType === 4) {
    promotionTipList.value.push('满减优惠')
    for (const item of data.productFullReductionList || []) {
      promotionTipList.value.push(`满${item.fullPrice}元减${item.reducePrice}元`)
    }
  } else if (promotionType === 5) {
    promotionTipList.value.push('限时优惠')
  }
}

// 初始化商品详情HTML
const initProductDesc = () => {
  let rawhtml = product.value.detailMobileHtml || ''

  // #ifdef H5
  const tempNode = document.createElement('div')
  tempNode.innerHTML = rawhtml
  const imgs = tempNode.getElementsByTagName('img')
  for (let i = 0; i < imgs.length; i++) {
    ;(imgs[i] as HTMLElement).style.width = '100%'
    ;(imgs[i] as HTMLElement).style.height = 'auto'
    ;(imgs[i] as HTMLElement).style.display = 'block'
  }
  desc.value = tempNode.innerHTML
  // #endif

  // #ifndef H5
  desc.value = rawhtml
  // #endif
}

// ===== 业务方法 =====

// 保存浏览记录
const saveReadHistory = () => {
  if (memberStore.hasLogin) {
    createReadHistoryAPI({
      productId: product.value.id,
      productName: product.value.name,
      productPic: product.value.pic,
      productPrice: String(product.value.price),
      productSubTitle: product.value.subTitle,
    })
  }
}

// 初始化收藏状态
const initProductCollection = async () => {
  if (memberStore.hasLogin) {
    try {
      const res = await getProductCollectionDetailAPI({ productId: product.value.id })
      favorite.value = res.data != null
    } catch (error) {
      console.error('查询收藏状态失败:', error)
    }
  }
}

// 规格改变时更新商品信息
const changeSpecInfo = () => {
  const skuStock = getSkuStock()
  if (skuStock) {
    product.value.originalPrice = skuStock.price
    if (product.value.promotionType === 1) {
      // 单品优惠使用促销价，SKU没有促销价时使用商品本身的促销价
      product.value.price = skuStock.promotionPrice ?? skuStock.price
    } else {
      product.value.price = skuStock.price
    }
    product.value.stock = skuStock.stock
  }
}

// 获取当前选中的SKU
const getSkuStock = (): PmsSkuStock | null => {
  for (const sku of skuStockList.value) {
    const spDataArr = JSON.parse(sku.spData)
    const availAbleSpecSet = new Map<string, string>()
    for (const sp of spDataArr) {
      availAbleSpecSet.set(sp.key, sp.value)
    }

    let correctCount = 0
    for (const item of specSelected.value) {
      const value = availAbleSpecSet.get(item.pname)
      if (value != null && value === item.name) {
        correctCount++
      }
    }

    if (correctCount === specSelected.value.length) {
      return sku
    }
  }
  return null
}

// ===== 事件处理方法 =====

// 返回上一页
const handleGoBack = () => {
  if (getCurrentPages().length > 1) uni.navigateBack({ delta: 1 })
  else uni.switchTab({ url: '/pages/index/index' })
}

// 切换规格弹窗
const handleToggleSpec = () => {
  if (specClass.value === 'show') {
    specClass.value = 'hide'
    setTimeout(() => {
      specClass.value = 'none'
    }, 250)
  } else if (specClass.value === 'none') {
    specClass.value = 'show'
  }
}

// 切换属性弹窗
const handleToggleAttr = () => {
  if (attrClass.value === 'show') {
    attrClass.value = 'hide'
    setTimeout(() => {
      attrClass.value = 'none'
    }, 250)
  } else if (attrClass.value === 'none') {
    attrClass.value = 'show'
  }
}

// 切换优惠券弹窗
const handleToggleCoupon = async (type?: string) => {
  try {
    if (type !== 'show') {
      couponState.value = 0
      return
    }
    const res = await getProductCouponListAPI(String(product.value.id))
    couponList.value = res.data || []

    if (!couponList.value || couponList.value.length === 0) {
      uni.showToast({
        title: '暂无可领优惠券',
        icon: 'none',
      })
      return
    }

    couponState.value = 1
  } catch (error) {
    console.error('获取优惠券列表失败:', error)
  }
}

// 选择规格
const handleSelectSpec = (index: number, pid: number) => {
  const list = specChildList.value
  list.forEach((item) => {
    if (item.pid === pid) {
      item.selected = false
    }
  })

  list[index].selected = true

  // 存储已选择
  specSelected.value = []
  list.forEach((item) => {
    if (item.selected) {
      specSelected.value.push(item)
    }
  })

  changeSpecInfo()
}

// 领取优惠券
const handleAddCoupon = async (coupon: SmsCoupon) => {
  handleToggleCoupon()
  try {
    await addMemberCouponAPI(String(coupon.id))
    uni.showToast({
      title: '领取优惠券成功！',
      duration: 2000,
    })
  } catch (error) {
    console.error('领取优惠券失败:', error)
  }
}

// 收藏/取消收藏
const handleToggleFavorite = async () => {
  if (!memberStore.hasLogin) {
    handleCheckLogin()
    return
  }

  try {
    if (favorite.value) {
      // 取消收藏
      await deleteProductCollectionAPI({ productId: product.value.id })
      uni.showToast({
        title: '取消收藏成功！',
        icon: 'none',
      })
    } else {
      // 收藏
      await createProductCollectionAPI({
        productId: product.value.id,
        productName: product.value.name,
        productPic: product.value.pic,
        productPrice: String(product.value.price),
        productSubTitle: product.value.subTitle,
      })
      uni.showToast({
        title: '收藏成功！',
        icon: 'none',
      })
    }
    favorite.value = !favorite.value
  } catch (error) {
    console.error('收藏操作失败:', error)
  }
}

// 购物车是当前商城唯一的普通订单入口。
const handleAddToCart = async (openCart = false) => {
  if (adding.value || product.value.stock <= 0) return
  if (!memberStore.hasLogin) {
    handleCheckLogin()
    return
  }

  const skuStock = getSkuStock()
  if (!skuStock) {
    uni.showToast({
      title: '请选择规格',
      icon: 'none',
    })
    return
  }

  try {
    adding.value = true
    await addCartAPI({
      price: product.value.price,
      productAttr: skuStock.spData,
      productBrand: product.value.brandName,
      productCategoryId: product.value.productCategoryId,
      productId: product.value.id,
      productName: product.value.name,
      productPic: product.value.pic,
      productSkuCode: skuStock.skuCode,
      productSkuId: skuStock.id,
      productSn: product.value.productSn,
      productSubTitle: product.value.subTitle,
      quantity: 1,
    })
    if (openCart) {
      uni.switchTab({ url: '/pages/cart/cart' })
      return
    }
    uni.showToast({
      title: '已加入购物车',
      duration: 1500,
    })
  } catch (error) {
    console.error('加入购物车失败:', error)
  } finally {
    adding.value = false
  }
}

// 跳转到品牌详情页
const handleNavToBrandDetail = () => {
  const id = brand.value.id
  uni.navigateTo({
    url: `/pages/brand/brandDetail?id=${id}`,
  })
}

// 检查登录状态
const handleCheckLogin = () => {
  uni.showModal({
    title: '提示',
    content: '你还没登录，是否要登录？',
    confirmText: '去登录',
    cancelText: '取消',
    success: (res) => {
      if (res.confirm) {
        uni.navigateTo({
          url: '/pages/public/login',
        })
      }
    },
  })
}
</script>

<style lang="scss" scoped>
.product-page {
  background: #f5f6f8;
  min-height: 100vh;
  font-size: 14px;
  color: #181a27;
  padding-bottom: calc(92px + env(safe-area-inset-bottom));
}
button {
  background: none;
  padding: 0;
  margin: 0;
  font-size: inherit;
  color: inherit;
  line-height: 1.5;
  border-radius: 0;
}
.not-found {
  text-align: center;
  padding: 30vh 16px;
  color: #727686;
}
.not-found navigator {
  margin-top: 20px;
  color: #f63461;
}
.custom-navbar {
  position: fixed;
  inset: 0 0 auto;
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  font-weight: 600;
  z-index: 4;
  box-sizing: content-box;
}
.nav-back {
  position: absolute;
  left: 16px;
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: white;
  box-shadow: 0 2px 14px #181a2710;
}
.crumb {
  display: none;
}
.product-shell {
  max-width: 1200px;
  margin: auto;
}
.carousel {
  background: white;
  padding: 32px 16px 8px;
}
.carousel swiper {
  width: 100%;
  height: min(74vw, 430px);
}
.carousel image {
  width: 100%;
  height: 100%;
}
.introduce-section {
  background: white;
  padding: 16px 20px 20px;
  border-radius: 0 0 18px 18px;
}
.brand-box {
  display: flex;
  align-items: center;
  gap: 4px;
  color: #727686;
  font-size: 13px;
  margin-bottom: 6px;
}
.title,
.subtitle {
  display: block;
}
.title {
  font-size: 21px;
  line-height: 1.4;
  font-weight: 700;
}
.subtitle,
.count,
.m-price,
.selected,
.time,
.tips {
  font-size: 13px;
  color: #727686;
}
.subtitle {
  line-height: 1.6;
  margin: 7px 0 16px;
}
.price-box {
  display: flex;
  align-items: center;
  gap: 12px;
}
.price {
  font-weight: 700;
  color: #f63461;
  font-size: 26px;
  letter-spacing: -0.5px;
}
.count {
  margin-left: auto;
}
.m-price {
  text-decoration: line-through;
}
.buy-info > .c-list,
.detail-desc {
  background: white;
  border-radius: 18px;
  margin: 14px 16px 0;
  padding: 4px 16px;
}
.c-row {
  display: flex;
  width: 100%;
  align-items: center;
  text-align: left;
  min-height: 54px;
  padding: 12px 0;
  gap: 10px;
}
.c-row + .c-row {
  border-top: 1px solid #f0f1f5;
}
.c-row .label,
.c-row .tit {
  color: #727686;
  min-width: 70px;
}
.c-row .con {
  flex: 1;
}
.detail-desc {
  line-height: 1.85;
  font-size: 14px;
  padding: 20px;
  overflow-wrap: anywhere;
}
.detail-heading {
  font-size: 18px;
  font-weight: 700;
  display: block;
  margin-bottom: 10px;
}
.detail-desc :deep(h3) {
  font-size: 15px;
}
.page-bottom {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  z-index: 5;
  background: white;
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom));
  display: flex;
  align-items: center;
  box-shadow: 0 -3px 16px #181a2709;
}
.p-b-btn :deep(.navigator-wrap) {
  display: flex;
  flex-direction: inherit;
  align-items: inherit;
  gap: inherit;
}
.p-b-btn {
  flex: none;
  font-size: 10px;
  gap: 4px;
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 38px;
  line-height: 1.4;
}
.red,
.active {
  color: #f63461;
}
.action-btn-group {
  display: flex;
  align-items: center;
  gap: 7px;
  flex: 1;
  margin-left: 10px;
}
.action-btn,
.btn {
  background: #f63461;
  color: white;
  font-weight: 600;
  height: 46px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  border-radius: 40px;
}
.action-btn {
  flex: 1;
}
.buy-now-btn {
  background: #fff0f4;
  color: #d72853;
  flex: 1.18;
}
.action-btn[disabled] {
  opacity: 0.55;
}
.popup,
.product-page > .mask {
  position: fixed;
  inset: 0;
  z-index: 999;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: #10122366;
  overscroll-behavior: contain;
}
.none,
.hide {
  display: none !important;
}
.layer,
.mask-content {
  width: 100%;
  max-width: 580px;
  max-height: 82vh;
  overflow: auto;
  overscroll-behavior: contain;
  background: white;
  padding: 22px 20px calc(22px + env(safe-area-inset-bottom));
  border-radius: 24px 24px 0 0;
}
.sheet-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18px;
  font-size: 18px;
  font-weight: 700;
}
.sheet-heading button {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: #f5f6f8;
}
.a-t {
  display: flex;
  align-items: center;
  gap: 14px;
}
.a-t image {
  width: 84px;
  height: 84px;
}
.stock {
  margin-left: 12px;
  font-size: 13px;
  color: #727686;
}
.selected {
  margin-top: 5px;
}
.attr-list {
  margin-top: 22px;
  font-weight: 600;
}
.item-list {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.item-list .tit {
  background: #f5f6f8;
  padding: 10px 18px;
  border: 1px solid transparent;
  border-radius: 22px;
  font-weight: 500;
  cursor: pointer;
}
.item-list .selected {
  margin: 0;
  color: #d72853;
  border-color: #f63461;
  background: #fff0f4;
  font-size: 14px;
}
.btn {
  margin-top: 28px;
  font-size: 15px;
}
.coupon-item {
  background: #fff0f4;
  padding: 16px;
  margin: 12px 0;
  border-radius: 14px;
  cursor: pointer;
}
.coupon-item .con {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.coupon-item .left,
.coupon-item .right {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.coupon-item .title {
  font-size: 16px;
}
.coupon-item .price:before {
  content: '¥';
}
@media (max-width: 385px) {
  .page-bottom {
    padding-inline: 9px;
  }
  .p-b-btn {
    width: 33px;
  }
  .action-btn {
    font-size: 11px;
  }
  .action-btn-group {
    margin-left: 6px;
    gap: 5px;
  }
}
@media (min-width: 900px) {
  .custom-navbar {
    display: none;
  }
  .product-page {
    padding: 0 32px 64px;
    min-height: calc(100vh - var(--joy-top, 0px));
  }
  .crumb {
    display: flex;
    align-items: center;
    gap: 10px;
    font-size: 14px;
    color: #727686;
    padding: 24px 0;
  }
  .crumb .clamp {
    max-width: 65%;
    color: #181a27;
  }
  .buy-panel {
    background: white;
    border-radius: 24px;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 5%;
    align-items: center;
    padding: clamp(28px, 4vw, 60px);
  }
  .carousel {
    padding: 20px;
    background: #f6f7fa;
    border-radius: 18px;
  }
  .carousel swiper {
    height: clamp(350px, 34vw, 480px);
    mix-blend-mode: multiply;
  }
  .introduce-section {
    padding: 0;
  }
  .title {
    font-size: clamp(24px, 2.3vw, 34px);
  }
  .subtitle {
    font-size: 15px;
    margin: 12px 0 24px;
  }
  .price {
    font-size: 32px;
  }
  .buy-info > .c-list {
    padding: 0;
    margin: 20px 0;
    border-top: 1px solid #eff0f4;
  }
  .page-bottom {
    position: static;
    padding: 0;
    box-shadow: none;
  }
  .action-btn {
    font-size: 14px;
    height: 50px;
  }
  .p-b-btn {
    width: 42px;
  }
  .page-bottom navigator:first-child,
  .page-bottom uni-navigator:first-child {
    display: none;
  }
  .detail-desc {
    margin: 22px 0 0;
    padding: 34px;
  }
  .popup,
  .product-page > .mask {
    align-items: center;
  }
  .layer,
  .mask-content {
    border-radius: 22px;
    padding: 28px;
  }
}
</style>
