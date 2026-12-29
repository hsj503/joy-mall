<template>
  <MemberShelf ref="shelf" kind="productCollection" />
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onPullDownRefresh, onReachBottom, onNavigationBarButtonTap } from '@dcloudio/uni-app'
import MemberShelf from './MemberShelf.vue'

const shelf = ref<InstanceType<typeof MemberShelf>>()
onPullDownRefresh(() => shelf.value?.load(true))
onReachBottom(() => shelf.value?.load())
onNavigationBarButtonTap(() => shelf.value?.clear())
</script>
