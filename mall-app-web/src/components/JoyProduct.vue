<template>
  <view
    class="joy-product"
    role="link"
    tabindex="0"
    :aria-label="item.name"
    @click="open"
    @keyup.enter="open"
  >
    <view class="photo">
      <image
        v-if="item.pic && !failed"
        :src="item.pic"
        mode="aspectFit"
        lazy-load
        @error="failed = true"
      />
      <JoyIcon v-else name="bag" :size="44" color="#b8bdca" />
      <text v-if="item.stock === 0" class="sold">已售罄</text>
    </view>
    <view class="info">
      <text class="title clamp" :title="item.name">{{ title }}</text>
      <text class="caption clamp">{{
        item.subTitle || item.productCategoryName || item.brandName
      }}</text>
      <view class="row">
        <text class="price"><text class="yuan">¥</text>{{ price }}</text>
        <view class="open"><JoyIcon name="arrow-right" :size="16" /></view>
      </view>
    </view>
  </view>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { PmsProduct } from '@/types/product'
import JoyIcon from './JoyIcon.vue'

const props = defineProps<{ item: PmsProduct }>()
const failed = ref(false)
watch(
  () => props.item.pic,
  () => {
    failed.value = false
  },
)
const title = computed(() =>
  props.item.name
    .replace(/^华为 HUAWEI /, '华为 ')
    .replace(/^Apple (?=iPhone|iPad|Mac|iMac)/, '')
    .replace(
      / (智能手机|智能手表|笔记本电脑|平板电脑|无线耳机|头戴式耳机|智能音箱|定位器|电脑)$/,
      '',
    ),
)
const price = computed(() =>
  Number(props.item.price).toLocaleString('zh-CN', { maximumFractionDigits: 2 }),
)
function open() {
  uni.navigateTo({ url: '/pages/product/product?id=' + props.item.id })
}
</script>
<style scoped lang="scss">
.joy-product {
  cursor: pointer;
  min-width: 0;
  background: #fff;
  border-radius: 18px;
  height: 100%;
  padding: 8px;
  display: flex;
  flex-direction: column;
  text-align: left;
  transition: box-shadow 0.2s, transform 0.2s;
}
.photo {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f7f7f9;
  border-radius: 13px;
  overflow: hidden;
  aspect-ratio: 1.07;
  width: 100%;
  > image {
    position: absolute;
    width: 87%;
    height: 87%;
    mix-blend-mode: multiply;
    transition: transform 0.35s;
  }
}
.sold {
  position: absolute;
  bottom: 8px;
  color: white;
  background: #1d2032bb;
  border-radius: 30px;
  padding: 4px 10px;
  font-size: 12px;
}
.info {
  padding: 12px 5px 5px;
  min-width: 0;
}
.title {
  font-size: 15px;
  line-height: 1.4;
  color: #181a27;
  font-weight: 650;
  letter-spacing: -0.2px;
}
.caption {
  font-size: 12px;
  line-height: 1.5;
  color: #727686;
  margin: 5px 0 11px;
}
.row,
.open {
  display: flex;
  align-items: center;
}
.row {
  justify-content: space-between;
}
.open {
  justify-content: center;
  width: 28px;
  height: 28px;
  background: #f4f5f7;
  border-radius: 50%;
}
.price {
  font: 700 19px/1.2 Arial, sans-serif;
  color: #ed2555;
  letter-spacing: -0.5px;
}
.yuan {
  font-size: 13px;
  margin-right: 3px;
}
@media (min-width: 900px) {
  .joy-product {
    padding: 10px;
    border-radius: 20px;
  }
  .info {
    padding: 16px 8px 8px;
  }
  .title {
    font-size: 17px;
  }
  .caption {
    font-size: 13px;
    margin: 6px 0 15px;
  }
  .price {
    font-size: 22px;
  }
  .open {
    width: 32px;
    height: 32px;
  }
}
@media (hover: hover) {
  .joy-product:hover {
    transform: translateY(-4px);
    box-shadow: 0 13px 35px #2524400c;
  }
  .joy-product:hover .photo > image {
    transform: scale(1.07);
  }
  .joy-product:hover .open {
    background: #ffe6ed;
  }
}
</style>
