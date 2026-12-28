<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showDialog, showFailToast, showSuccessToast } from 'vant'
import { ApiError, getErrorMessage } from '@/api/http'
import BrandMark from '@/components/BrandMark.vue'
import HeroDroneArt from '@/components/HeroDroneArt.vue'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/utils/redirect'
import {
  passwordChecks,
  validatePassword,
  validatePhone,
  validateUsername,
} from '@/utils/validation'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const username = ref('')
const nickname = ref('')
const phone = ref('')
const password = ref('')
const confirmPassword = ref('')
const showPassword = ref(false)
const showConfirm = ref(false)
const loading = ref(false)
const formError = ref('')

const errors = reactive({
  username: '',
  nickname: '',
  phone: '',
  password: '',
  confirm: '',
})

const redirectTarget = computed(() => safeRedirect(route.query.redirect))
const loginLink = computed(() =>
  redirectTarget.value ? { path: '/login', query: { redirect: redirectTarget.value } } : '/login',
)
const checks = computed(() => passwordChecks(password.value))

function clearFieldError(key: keyof typeof errors): void {
  errors[key] = ''
  formError.value = ''
}

function validate(): boolean {
  errors.username = validateUsername(username.value) ?? ''
  errors.nickname = nickname.value.trim().length > 50 ? '昵称不能超过 50 个字' : ''
  errors.phone = validatePhone(phone.value) ?? ''
  errors.password = validatePassword(password.value) ?? ''
  if (!confirmPassword.value) errors.confirm = '请再次输入密码'
  else if (confirmPassword.value !== password.value) errors.confirm = '两次输入的密码不一致'
  else errors.confirm = ''
  return !errors.username && !errors.nickname && !errors.phone && !errors.password && !errors.confirm
}

async function onSubmit(): Promise<void> {
  if (loading.value) return
  formError.value = ''
  if (!validate()) return
  loading.value = true
  try {
    const payload = {
      username: username.value.trim(),
      phone: phone.value.trim(),
      password: password.value,
      nickname: nickname.value.trim() || undefined,
    }
    const result = await auth.register(payload)
    if (result.user.role !== 'CUSTOMER') {
      await auth.logout()
      void showDialog({
        title: '请使用工作台登录',
        message: '当前账号不是消费者账号，点餐平台仅支持消费者登录。请前往工作台使用。',
        confirmButtonText: '知道了',
        confirmButtonColor: '#0E8C82',
      }).catch(() => undefined)
      return
    }
    showSuccessToast('注册成功，已为你登录')
    await router.replace(redirectTarget.value || '/home')
  } catch (error) {
    const message = getErrorMessage(error, '注册失败，请稍后重试')
    if (error instanceof ApiError && error.code === 20006) {
      errors.phone = '该手机号已注册，请直接登录或更换手机号'
      document.getElementById('reg-phone')?.focus()
      return
    }
    formError.value = message
    showFailToast(message)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <section class="auth-hero auth-hero--compact">
      <div class="auth-hero__top">
        <div class="auth-brand">
          <BrandMark :size="36" />
          <span class="auth-brand__text">
            <span class="auth-brand__name">翼递<small>WingGo</small></span>
            <span class="auth-brand__sub">CAMPUS AIR DELIVERY</span>
          </span>
        </div>
        <router-link :to="loginLink" class="auth-browse"><van-icon name="arrow-left" /> 返回登录</router-link>
      </div>

      <div class="auth-hero__art">
        <HeroDroneArt />
      </div>

      <div class="auth-hero__copy">
        <p class="auth-hero__kicker"><i class="live-dot" aria-hidden="true"></i> 新用户注册</p>
        <h1 class="auth-hero__title">加入翼递WingGo，<br /><em>等一场低空投递。</em></h1>
        <p class="auth-hero__sub">注册成为消费者，开启校园低空外卖之旅。</p>
      </div>
    </section>

    <main class="auth-panel">
      <div class="auth-panel__head">
        <h2>创建消费者账号</h2>
        <p>仅需几步，马上出发；注册成功后将自动登录</p>
      </div>

      <form class="auth-form" novalidate @submit.prevent="onSubmit">
        <p v-if="formError" class="form-error" role="alert">
          <van-icon name="warning-o" />
          <span>{{ formError }}</span>
        </p>

        <div class="field">
          <label class="field__label" for="reg-username">用户名 <small>3–30 位字母、数字或下划线</small></label>
          <div class="field__control" :class="{ 'is-error': errors.username }">
            <van-icon name="user-o" class="field__icon" />
            <input
              id="reg-username"
              v-model="username"
              type="text"
              name="username"
              autocomplete="username"
              autocapitalize="none"
              spellcheck="false"
              maxlength="30"
              placeholder="设置登录用户名"
              :aria-invalid="Boolean(errors.username)"
              @input="clearFieldError('username')"
            />
          </div>
          <p v-if="errors.username" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.username }}
          </p>
        </div>

        <div class="field">
          <label class="field__label" for="reg-nickname">昵称 <small>选填</small></label>
          <div class="field__control" :class="{ 'is-error': errors.nickname }">
            <van-icon name="smile-o" class="field__icon" />
            <input
              id="reg-nickname"
              v-model="nickname"
              type="text"
              name="nickname"
              autocomplete="nickname"
              maxlength="50"
              placeholder="怎么称呼你？"
              :aria-invalid="Boolean(errors.nickname)"
              @input="clearFieldError('nickname')"
            />
          </div>
          <p v-if="errors.nickname" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.nickname }}
          </p>
        </div>

        <div class="field">
          <label class="field__label" for="reg-phone">手机号 <small>11 位大陆手机号</small></label>
          <div class="field__control" :class="{ 'is-error': errors.phone }">
            <van-icon name="phone-o" class="field__icon" />
            <input
              id="reg-phone"
              v-model="phone"
              type="tel"
              inputmode="numeric"
              name="tel"
              autocomplete="tel"
              maxlength="11"
              placeholder="请输入手机号"
              :aria-invalid="Boolean(errors.phone)"
              @input="clearFieldError('phone')"
            />
          </div>
          <p v-if="errors.phone" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.phone }}
          </p>
        </div>

        <div class="field">
          <label class="field__label" for="reg-password">设置密码 <small>8–32 位，含字母和数字</small></label>
          <div class="field__control" :class="{ 'is-error': errors.password }">
            <van-icon name="lock" class="field__icon" />
            <input
              id="reg-password"
              v-model="password"
              :type="showPassword ? 'text' : 'password'"
              name="new-password"
              autocomplete="new-password"
              maxlength="32"
              placeholder="请设置登录密码"
              :aria-invalid="Boolean(errors.password)"
              @input="clearFieldError('password')"
            />
            <button
              type="button"
              class="field__action"
              :aria-label="showPassword ? '隐藏密码' : '显示密码'"
              :aria-pressed="showPassword"
              @click="showPassword = !showPassword"
            >
              <van-icon :name="showPassword ? 'eye-o' : 'closed-eye'" />
            </button>
          </div>
          <div class="pw-checks" aria-label="密码规则">
            <span class="pw-check" :class="{ 'is-ok': checks.length }">
              <van-icon :name="checks.length ? 'passed' : 'circle'" /> 8–32 位
            </span>
            <span class="pw-check" :class="{ 'is-ok': checks.letter }">
              <van-icon :name="checks.letter ? 'passed' : 'circle'" /> 含字母
            </span>
            <span class="pw-check" :class="{ 'is-ok': checks.digit }">
              <van-icon :name="checks.digit ? 'passed' : 'circle'" /> 含数字
            </span>
          </div>
          <p v-if="errors.password" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.password }}
          </p>
        </div>

        <div class="field">
          <label class="field__label" for="reg-confirm">确认密码</label>
          <div class="field__control" :class="{ 'is-error': errors.confirm }">
            <van-icon name="shield-o" class="field__icon" />
            <input
              id="reg-confirm"
              v-model="confirmPassword"
              :type="showConfirm ? 'text' : 'password'"
              name="confirm-password"
              autocomplete="new-password"
              maxlength="32"
              placeholder="请再次输入密码"
              :aria-invalid="Boolean(errors.confirm)"
              @input="clearFieldError('confirm')"
            />
            <button
              type="button"
              class="field__action"
              :aria-label="showConfirm ? '隐藏确认密码' : '显示确认密码'"
              :aria-pressed="showConfirm"
              @click="showConfirm = !showConfirm"
            >
              <van-icon :name="showConfirm ? 'eye-o' : 'closed-eye'" />
            </button>
          </div>
          <p v-if="errors.confirm" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.confirm }}
          </p>
        </div>

        <button
          type="submit"
          class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block auth-form__submit"
          :disabled="loading"
          :aria-busy="loading"
        >
          <van-loading v-if="loading" size="18" color="currentColor" />
          <span>{{ loading ? '注册中…' : '注册并登录' }}</span>
          <van-icon v-if="!loading" name="arrow" />
        </button>

        <p class="field__hint">
          本系统为课程教学演示原型，仅注册消费者账号；不涉及真实支付、实名认证或空域申请。如需商家入驻，可在登录后前往「我的 → 商家入驻申请」。
        </p>
      </form>

      <p class="auth-switch">已有账号？<router-link :to="loginLink">去登录</router-link></p>
      <p class="auth-foot">翼递WingGo · 教学演示原型｜支付与无人机配送均为模拟</p>
    </main>
  </div>
</template>
