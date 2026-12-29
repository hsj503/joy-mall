<template>
  <view class="access">
    <view class="access-shell">
      <view class="art">
        <view class="identity" @click="home">
          <image class="logo" src="/static/joy/logo.svg" mode="aspectFit" />
          <text>JoyMall</text>
        </view>
        <text class="headline">探索你的数码日常</text>
        <view class="orbit"></view>
        <image
          class="device"
          :src="register ? '/static/catalog/26.webp' : '/static/catalog/37.webp'"
          mode="aspectFit"
        />
      </view>
      <view class="wrapper">
        <view class="back" @click="back"><JoyIcon name="back" :size="19" />返回</view>
        <view class="intro">
          <image class="logo" src="/static/joy/logo.svg" mode="aspectFit" />
          <text class="welcome">{{ register ? '创建账号' : '欢迎回来' }}</text>
          <text class="hint">{{
            register ? '注册 JoyMall，收藏你喜欢的商品' : '登录 JoyMall，继续探索你的收藏和订单'
          }}</text>
        </view>

        <view class="input-item">
          <text>用户名</text>
          <view class="control">
            <JoyIcon name="user" :size="19" color="#727686" />
            <input v-model="form.username" type="text" placeholder="请输入用户名" :maxlength="20" />
          </view>
        </view>
        <view v-if="register" class="input-item">
          <text>手机号码</text>
          <view class="control">
            <JoyIcon name="phone" :size="19" color="#727686" />
            <input
              v-model="form.telephone"
              type="number"
              placeholder="请输入 11 位手机号码"
              :maxlength="11"
            />
          </view>
        </view>
        <view class="input-item">
          <text>密码</text>
          <view class="control">
            <JoyIcon name="lock" :size="19" color="#727686" />
            <input
              v-model="form.password"
              :password="!reveal"
              :maxlength="20"
              :placeholder="register ? '请设置密码' : '请输入密码'"
              @confirm="!register && submit()"
            />
            <button
              class="toggle"
              :aria-label="reveal ? '隐藏密码' : '显示密码'"
              @click="reveal = !reveal"
            >
              <JoyIcon name="eye" :size="20" :color="reveal ? '#f63461' : '#727686'" />
            </button>
          </view>
        </view>
        <view v-if="register" class="input-item">
          <text>验证码</text>
          <view class="control">
            <JoyIcon name="shield" :size="19" color="#727686" />
            <input
              v-model="form.authCode"
              type="text"
              :maxlength="6"
              placeholder="输入验证码"
              @confirm="submit"
            />
            <button class="code" :disabled="countdown > 0 || sending" @click="requestCode">
              {{ countdown > 0 ? countdown + ' 秒后重试' : sending ? '获取中' : '获取验证码' }}
            </button>
          </view>
        </view>

        <button class="confirm-btn" :loading="busy" :disabled="busy" @click="submit">
          {{ register ? '注册' : '登录' }}
        </button>
        <view class="switch">
          {{ register ? '已有账号？' : '还没有账号？' }}
          <text @click="switchMode">{{ register ? '去登录' : '立即注册' }}</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { onUnmounted, reactive, ref } from 'vue'
import JoyIcon from '@/components/JoyIcon.vue'
import { useMemberStore } from '@/stores/member'
import { getAuthCodeAPI, registerAPI } from '@/apis/member'
import type { RegisterParam } from '@/types/member'

const props = defineProps<{ register: boolean }>()
const memberStore = useMemberStore()
const reveal = ref(false)
const sending = ref(false)
const busy = ref(false)
const countdown = ref(0)
const form = reactive<RegisterParam>({
  username: props.register ? '' : uni.getStorageSync('username') || '',
  telephone: '',
  password: '',
  authCode: '',
})
let timer: ReturnType<typeof setInterval> | undefined
let redirect: ReturnType<typeof setTimeout> | undefined
let active = true

onUnmounted(() => {
  active = false
  clearInterval(timer)
  clearTimeout(redirect)
})

const home = () => uni.switchTab({ url: '/pages/index/index' })
const back = () => (getCurrentPages().length > 1 ? uni.navigateBack() : home())
const switchMode = () =>
  uni.redirectTo({
    url: props.register ? '/pages/public/login' : '/pages/public/register?mode=register',
  })
const toast = (title: string) => uni.showToast({ title, icon: 'none' })
const validPhone = () => /^1[3-9]\d{9}$/.test(form.telephone)

async function requestCode() {
  if (countdown.value || sending.value) return
  if (!validPhone()) return toast('请输入正确的手机号码')
  sending.value = true
  try {
    const res = await getAuthCodeAPI(form.telephone)
    if (!active) return
    uni.showToast({
      title: res.data ? '验证码为 ' + res.data : '验证码已发送',
      duration: 5000,
      icon: 'none',
    })
    countdown.value = 60
    timer = setInterval(() => {
      if (--countdown.value <= 0) clearInterval(timer)
    }, 1000)
  } catch {
    toast('暂时无法获取验证码，请稍后重试')
  } finally {
    sending.value = false
  }
}

async function submit() {
  if (busy.value) return
  form.username = form.username.trim()
  if (!form.username || !form.password) return toast('请输入用户名和密码')
  if (props.register && !validPhone()) return toast('请输入正确的手机号码')
  if (props.register && !form.authCode) return toast('请输入验证码')
  busy.value = true
  try {
    if (props.register) {
      await registerAPI({ ...form })
      uni.setStorageSync('username', form.username)
    } else {
      await memberStore.memberLogin(form.username, form.password)
    }
    if (!active) return
    form.password = ''
    uni.showToast({
      title: props.register ? '注册成功' : '登录成功',
      icon: 'success',
      duration: 800,
    })
    redirect = setTimeout(() => {
      if (props.register) switchMode()
      else back()
    }, 800)
  } catch {
    busy.value = false
    toast(props.register ? '注册失败，请核对信息后重试' : '登录失败，请核对账号和密码')
  }
}
</script>

<style scoped lang="scss">
.access {
  min-height: calc(100vh - var(--joy-top, 0px));
  padding: calc(var(--status-bar-height, 0px) + 16px) 24px 40px;
  background: radial-gradient(ellipse at 95% 0%, #e8e3ff 0, transparent 44%),
    linear-gradient(170deg, #ffedf1, white 39%);
  color: #181a27;
}
.wrapper {
  max-width: 425px;
  margin: auto;
}
.art {
  display: none;
}
.back,
.identity,
.control,
.toggle {
  display: flex;
  align-items: center;
}
.back {
  gap: 4px;
  width: fit-content;
  min-height: 38px;
  font-size: 14px;
  cursor: pointer;
}
.logo {
  width: 48px;
  height: 48px;
  display: block;
}
.intro {
  margin: 36px 0 30px;
}
.welcome {
  display: block;
  font-size: 31px;
  font-weight: 750;
  margin: 16px 0 8px;
  letter-spacing: -1px;
}
.hint,
.switch {
  color: #727686;
  font-size: 14px;
}
.input-item {
  font-size: 14px;
  font-weight: 600;
  margin: 18px 0;
}
.control {
  margin-top: 9px;
  padding: 0 14px;
  height: 50px;
  gap: 10px;
  border: 1px solid #e4e5ea;
  border-radius: 14px;
  background: #fff;
  &:focus-within {
    border-color: #f63461;
    box-shadow: 0 0 0 3px #fff0f4;
  }
  input {
    flex: 1;
    min-width: 0;
    height: 100%;
    font-weight: 400;
    font-size: 15px;
  }
}
.toggle,
.code {
  margin: 0;
  background: none;
  padding: 0;
  min-height: 40px;
}
.code {
  font-size: 13px;
  color: #da244c;
}
.code[disabled] {
  color: #727686;
}
.confirm-btn {
  margin: 28px 0 20px;
  border-radius: 50px;
  color: #fff;
  line-height: 50px;
  font-size: 16px;
  font-weight: 650;
  background: #f63461;
  box-shadow: 0 10px 22px #f6346129;
  &:hover {
    background: #e82a56;
  }
}
.switch {
  text-align: center;
}
.switch text {
  color: #d9234d;
  font-weight: 600;
  cursor: pointer;
}
@media (min-width: 900px) {
  .access {
    padding: 36px 32px;
    display: grid;
    align-items: center;
    background: #f5f6f8;
  }
  .access-shell {
    width: 100%;
    max-width: 1050px;
    margin: auto;
    background: white;
    border-radius: 30px;
    display: grid;
    grid-template-columns: 46% 54%;
    overflow: hidden;
    box-shadow: 0 12px 45px #2119380b;
  }
  .art {
    display: block;
    position: relative;
    overflow: hidden;
    padding: 58px 40px;
    background: radial-gradient(ellipse at 78% 92%, #fcb1c8 0, transparent 54%),
      linear-gradient(145deg, #e0dcff, #f9f1fc 57%, #ffe6ea);
  }
  .identity {
    gap: 11px;
    font-size: 25px;
    letter-spacing: -1px;
    font-weight: 800;
    cursor: pointer;
  }
  .identity .logo {
    width: 40px;
    height: 40px;
  }
  .headline {
    display: block;
    font-size: clamp(26px, 2.4vw, 34px);
    margin-top: 25px;
    font-weight: 750;
  }
  .device {
    position: absolute;
    width: 94%;
    left: 3%;
    height: 65%;
    bottom: 2%;
    transform: rotate(-11deg);
    mix-blend-mode: multiply;
  }
  .orbit {
    position: absolute;
    width: 155%;
    height: 53%;
    border: 1px solid #ffffffa8;
    border-radius: 50%;
    top: 38%;
    left: -26%;
    transform: rotate(-26deg);
  }
  .wrapper {
    width: 100%;
    max-width: 490px;
    padding: 36px 44px 48px;
  }
  .intro {
    margin-top: 24px;
  }
  .intro .logo {
    display: none;
  }
}
</style>
