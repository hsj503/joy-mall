<template>
  <view class="help-page">
    <view class="hero">
      <text class="hero-title">帮助中心 · 售后知识库</text>
      <text class="hero-sub">常见问题由 FastGPT 售后知识库检索生成，答案保留引用溯源</text>
    </view>

    <view class="kb-search">
      <input
        class="kb-input"
        v-model="question"
        placeholder="输入售后问题，例如：七天无理由怎么退？"
        confirm-type="search"
        @confirm="askAi"
      />
      <button class="kb-btn" size="mini" @click="askAi">AI 问答</button>
    </view>

    <view class="kb-entry" @click="goAssistant">
      <view class="entry-left">
        <text class="entry-title">AI 智能客服</text>
        <text class="entry-desc">进入对话页，支持多轮追问与商品推荐</text>
      </view>
      <text class="entry-arrow">›</text>
    </view>

    <view class="section">
      <text class="section-title">常见问题（知识库语料示例）</text>
      <view v-for="(faq, index) in faqs" :key="index" class="faq-item" @click="askFaq(faq.question)">
        <text class="faq-q">{{ faq.question }}</text>
        <text class="faq-a">{{ faq.answer }}</text>
        <text class="faq-ref">引用来源：{{ faq.reference }}</text>
      </view>
    </view>

    <view class="notice">
      <text class="notice-title">关于 mock-mode</text>
      <text class="notice-text">
        当前未配置 FastGPT / Dify 的真实 api-key 与知识库 ID，后端运行在
        ai.provider.mock-mode=true：不发真实 HTTP，返回带 [MOCK] 标记的示例答案。
        填入真实凭证并把 mock-mode 改为 false 后，本页问答与导购链路即切换为真实知识库，
        无需改动前端代码。
      </text>
    </view>

    <view class="notice">
      <text class="notice-title">混合检索入口</text>
      <text class="notice-text" @click="goAssistant">
        前往 AI 导购页可查看 /search/hybrid 的召回来源对比（关键词召回 / 向量召回 / 双路命中）
        与 RRF 融合结果，点击「查看召回来源」即可。
      </text>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'

const question = ref<string>('')

const faqs = [
  {
    question: '七天无理由退货怎么申请？',
    answer: '在「我的订单」中选择对应订单，点击申请售后，选择七天无理由并填写原因；商品需保持完好、配件齐全。',
    reference: '售后政策文档 · 退货规则 v1.0',
  },
  {
    question: '商品签收后发现有破损怎么办？',
    answer: '请在签收后 48 小时内拍照留证并联系客服，核实后可走换货或退款流程，运费由商家承担。',
    reference: '售后政策文档 · 破损处理 v1.0',
  },
  {
    question: '发票什么时候开具？',
    answer: '订单完成后可在订单详情申请电子发票，通常 1-3 个工作日开具并发送到预留邮箱。',
    reference: '常见问题库 · 发票与报销',
  },
  {
    question: '优惠券可以叠加使用吗？',
    answer: '同一订单仅可使用一张平台券，品类券可与平台券叠加，具体以结算页展示为准。',
    reference: '常见问题库 · 优惠券规则',
  },
]

const askAi = () => {
  const q = question.value.trim()
  if (!q) {
    uni.showToast({ icon: 'none', title: '请输入要咨询的问题' })
    return
  }
  uni.navigateTo({
    url: `/pages/ai/assistant?question=${encodeURIComponent(q)}`,
  })
}

const askFaq = (q: string) => {
  question.value = q
  askAi()
}

const goAssistant = () => {
  uni.navigateTo({ url: '/pages/ai/assistant' })
}
</script>

<style scoped>
.help-page {
  min-height: 100vh;
  background: #f8f8f8;
  padding: 24rpx;
}
.hero {
  background: linear-gradient(135deg, #fa436a, #ff8a9b);
  border-radius: 20rpx;
  padding: 32rpx;
}
.hero-title {
  display: block;
  font-size: 36rpx;
  font-weight: bold;
  color: #ffffff;
}
.hero-sub {
  display: block;
  margin-top: 12rpx;
  font-size: 24rpx;
  color: #fff2f5;
  line-height: 36rpx;
}
.kb-search {
  display: flex;
  align-items: center;
  background: #ffffff;
  border-radius: 16rpx;
  padding: 16rpx;
  margin-top: 24rpx;
}
.kb-input {
  flex: 1;
  height: 68rpx;
  background: #f2f3f5;
  border-radius: 34rpx;
  padding: 0 24rpx;
  font-size: 26rpx;
}
.kb-btn {
  margin: 0 0 0 12rpx;
  background: #fa436a;
  color: #ffffff;
  border-radius: 32rpx;
  font-size: 24rpx;
}
.kb-entry {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #ffffff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-top: 20rpx;
}
.entry-title {
  display: block;
  font-size: 30rpx;
  font-weight: bold;
  color: #303133;
}
.entry-desc {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: #909399;
}
.entry-arrow {
  font-size: 48rpx;
  color: #c0c4cc;
}
.section {
  margin-top: 28rpx;
}
.section-title {
  font-size: 28rpx;
  font-weight: bold;
  color: #303133;
}
.faq-item {
  background: #ffffff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-top: 16rpx;
}
.faq-q {
  display: block;
  font-size: 28rpx;
  font-weight: 500;
  color: #303133;
}
.faq-a {
  display: block;
  margin-top: 12rpx;
  font-size: 24rpx;
  color: #606266;
  line-height: 38rpx;
}
.faq-ref {
  display: block;
  margin-top: 12rpx;
  font-size: 22rpx;
  color: #409eff;
}
.notice {
  background: #ffffff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-top: 20rpx;
}
.notice-title {
  display: block;
  font-size: 26rpx;
  font-weight: bold;
  color: #303133;
}
.notice-text {
  display: block;
  margin-top: 12rpx;
  font-size: 24rpx;
  color: #909399;
  line-height: 38rpx;
}
</style>
