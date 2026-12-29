<template>
  <JoyCollection mode="hot" :items="items" :status="status" @more="load" />
</template>

<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import JoyCollection from '@/components/JoyCollection.vue'
import { useJoyFeed } from '@/composables/useJoyFeed'
import { getHotProductListAPI } from '@/apis/home'
import type { PmsProduct } from '@/types/product'

const { items, status, load } = useJoyFeed<PmsProduct>(
  async (page) => ({
    list: (await getHotProductListAPI(page)).data,
  }),
  8,
)

onLoad(() => {
  void load()
})
</script>
