<template>
  <view class="search-page">
    <text class="page-title">搜索商品</text>
    <view class="search-bar">
      <view class="search-input-wrap">
        <JoyIcon name="search" :size="20" color="#727686" />
        <input
          v-model="keyword"
          class="search-input"
          type="text"
          placeholder="搜索商品名称或型号"
          confirm-type="search"
          :focus="true"
          @confirm="search(keyword)"
        />
        <button v-if="keyword" class="clear" aria-label="清空搜索框" @click="keyword = ''">
          <JoyIcon name="close" :size="16" color="#727686" />
        </button>
      </view>
      <button class="search-action-btn" @click="search(keyword)">搜索</button>
    </view>

    <view v-if="searchStore.historyList.length" class="section">
      <view class="section-header">
        <text>最近搜索</text>
        <button class="action" @click="clearHistory">
          <JoyIcon name="trash" :size="16" color="#727686" /> 清空
        </button>
      </view>
      <view class="history-list">
        <view v-for="item in searchStore.historyList" :key="item" class="history-item">
          <button class="history-text clamp" @click="search(item)">{{ item }}</button>
          <button
            class="remove"
            :aria-label="'删除 ' + item"
            @click="searchStore.removeKeyword(item)"
          >
            <JoyIcon name="close" :size="13" color="#727686" />
          </button>
        </view>
      </view>
    </view>

    <view class="section">
      <view class="section-header">
        <text>试试这些</text>
        <button class="action" @click="search('')"
          >全部商品 <JoyIcon name="chevron-right" :size="15" color="#727686"
        /></button>
      </view>
      <view class="topics">
        <button v-for="item in topics" :key="item.term" @click="search(item.term)">
          <image :src="'/static/catalog/' + item.pic + '.webp'" mode="aspectFit" />
          <text>{{ item.term }}</text>
        </button>
      </view>
    </view>
    <button class="assistant" @click="openGuide">
      <JoyIcon name="sparkle" :size="21" color="#f63461" />
      <text>按预算和用途挑选，问问 AI 导购</text>
      <JoyIcon name="arrow-right" :size="18" color="#f63461" />
    </button>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import JoyIcon from '@/components/JoyIcon.vue'
import { useSearchStore } from '@/stores/search'

const searchStore = useSearchStore()
const keyword = ref('')
const topics = [
  { term: 'iPhone 17e', pic: 37 },
  { term: 'Pura 90', pic: 26 },
  { term: 'MacBook', pic: 39 },
  { term: 'AirPods', pic: 44 },
  { term: 'iPad', pic: 38 },
  { term: 'Apple Watch', pic: 32 },
]

onLoad((options) => {
  const value = options?.keyword || ''
  try {
    keyword.value = decodeURIComponent(value)
  } catch {
    keyword.value = value
  }
})

function search(value: string) {
  const term = value.trim()
  if (term) searchStore.addKeyword(term)
  uni.navigateTo({
    url: '/pages/product/list' + (term ? '?keyword=' + encodeURIComponent(term) : ''),
  })
}

function clearHistory() {
  uni.showModal({
    title: '清空最近搜索？',
    content: '将删除本机保存的全部搜索记录。',
    confirmColor: '#f63461',
    success: (result) => {
      if (result.confirm) searchStore.clearHistory()
    },
  })
}

function openGuide() {
  uni.navigateTo({ url: '/pages/ai/assistant' })
}
</script>

<style lang="scss" scoped>
.search-page {
  width: min(100%, 864px);
  margin: 0 auto;
  color: #181a27;
  padding: 18px 16px 40px;
}
.page-title {
  display: none;
}
button {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  padding: 0;
  background: transparent;
  margin: 0;
  font-size: 14px;
  line-height: 1.4;
  color: inherit;
  border-radius: 0;
  cursor: pointer;
}
.search-bar,
.search-input-wrap,
.section-header,
.history-list,
.history-item {
  display: flex;
  align-items: center;
}
.search-bar {
  gap: 10px;
}
.search-input-wrap {
  flex: 1;
  min-width: 0;
  gap: 9px;
  height: 46px;
  background: #fff;
  padding: 0 10px 0 15px;
  border: 1px solid #dbdde5;
  border-radius: 28px;
  &:focus-within {
    border-color: #f63461;
  }
}
.search-input {
  flex: 1;
  min-width: 0;
  font-size: 15px;
  color: #181a27;
}
.clear {
  width: 28px;
  height: 34px;
}
.search-action-btn {
  border-radius: 28px;
  height: 46px;
  padding: 0 22px;
  font-weight: 600;
  color: white;
  background: #181a27;
}
.section {
  margin-top: 30px;
}
.section-header {
  justify-content: space-between;
  font-size: 18px;
  font-weight: 650;
  margin-bottom: 12px;
}
.action {
  height: 32px;
  font-size: 13px;
  color: #696e7f;
  font-weight: 400;
}
.history-list {
  flex-wrap: wrap;
  gap: 10px;
}
.history-item {
  max-width: 100%;
  background: #fff;
  border-radius: 20px;
  border: 1px solid #e8e9ee;
}
.history-text {
  padding: 9px 0 9px 14px;
  display: block;
  min-width: 0;
}
.remove {
  width: 32px;
  min-height: 36px;
  flex-shrink: 0;
}
.topics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  button {
    justify-content: flex-start;
    padding: 10px 8px;
    border-radius: 16px;
    min-width: 0;
    background: #fff;
    font-weight: 600;
    text-align: left;
    border: 1px solid #eeeff3;
    &:hover {
      border-color: #ffa4b7;
    }
  }
  image {
    width: 40px;
    height: 50px;
    flex-shrink: 0;
  }
}
.assistant {
  margin-top: 24px;
  width: 100%;
  border-radius: 18px;
  color: #9b2040;
  background: linear-gradient(110deg, #ffe6ee, #f1ecfe);
  padding: 20px 16px;
  gap: 10px;
  text {
    flex: 1;
    text-align: left;
    font-weight: 600;
  }
}
@media (min-width: 640px) {
  .topics {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 16px;
    button {
      padding: 14px;
      gap: 12px;
      font-size: 16px;
    }
    image {
      width: 56px;
      height: 64px;
    }
  }
}
@media (min-width: 900px) {
  .search-page {
    padding: 56px 32px;
  }
  .page-title {
    display: block;
    font-size: 32px;
    font-weight: 700;
    margin-bottom: 24px;
  }
  .search-action-btn {
    padding: 0 36px;
  }
  .section {
    margin-top: 42px;
  }
}
</style>
