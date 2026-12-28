<script setup lang="ts">
import { workspaceEntry } from '@/workspace'
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showDialog, showFailToast, showSuccessToast, showToast } from 'vant'
import { getErrorMessage } from '@/api/http'
import BrandMark from '@/components/BrandMark.vue'
import HeroDroneArt from '@/components/HeroDroneArt.vue'
import { useAuthStore } from '@/stores/auth'
import { queryString, safeRedirect } from '@/utils/redirect'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const DEMO_ACCOUNT = 'customer1'
const DEMO_PASSWORD = 'WingGo@2026'

const account = ref('')
const password = ref('')
const showPassword = ref(false)
const loading = ref(false)
const formError = ref('')

const errors = reactive({ account: '', password: '' })

const notice = computed(() => queryString(route.query.notice))
const redirectTarget = computed(() => safeRedirect(route.query.redirect))
const registerLink = computed(() =>
  redirectTarget.value ? { path: '/register', query: { redirect: redirectTarget.value } } : '/register',
)

function clearError(key: 'account' | 'password'): void {
  errors[key] = ''
  formError.value = ''
}

function fillDemo(): void {
  account.value = DEMO_ACCOUNT
  password.value = DEMO_PASSWORD
  errors.account = ''
  errors.password = ''
  formError.value = ''
  showToast('已填入演示账号')
}

function validate(): boolean {
  errors.account = account.value.trim() ? '' : '请输入手机号或用户名'
  errors.password = password.value ? '' : '请输入密码'
  return !errors.account && !errors.password
}

async function onSubmit(): Promise<void> {
  if (loading.value) return
  formError.value = ''
  if (!validate()) return
  loading.value = true
  try {
    const result = await auth.login({ account: account.value.trim(), password: password.value })
    if (result.user.role !== 'CUSTOMER') {
      // 点餐平台仅面向消费者：清出非消费者会话并提示前往工作台
      await auth.logout()
      await showDialog({
        title: '请使用工作台登录',
        message: `「${result.user.nickname || result.user.username}」是${result.user.roleLabel || '非消费者'}账号，点餐平台仅支持消费者登录。\n请前往工作台登录使用。`,
        confirmButtonText: '进入工作台',
        showCancelButton: true,
        cancelButtonText: '留在这里',
        confirmButtonColor: '#0E8C82',
      }).then(() => window.location.assign(workspaceEntry)).catch(() => undefined)
      return
    }
    showSuccessToast('登录成功')
    await router.replace(redirectTarget.value || '/home')
  } catch (error) {
    const message = getErrorMessage(error, '登录失败，请稍后重试')
    formError.value = message
    showFailToast(message)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <section class="auth-hero">
      <div class="auth-hero__top">
        <div class="auth-brand">
          <BrandMark :size="38" />
          <span class="auth-brand__text">
            <span class="auth-brand__name">翼递<small>WingGo</small></span>
            <span class="auth-brand__sub">CAMPUS AIR DELIVERY</span>
          </span>
        </div>
        <router-link to="/home" class="auth-browse">先逛逛 <van-icon name="arrow" /></router-link>
      </div>

      <div class="auth-hero__art">
        <HeroDroneArt />
      </div>

      <div class="auth-hero__copy">
        <p class="auth-hero__kicker"><i class="live-dot" aria-hidden="true"></i> 无人机外卖配送平台 · 教学演示</p>
        <h1 class="auth-hero__title">热乎的，<br /><em>从天上到楼下。</em></h1>
        <p class="auth-hero__sub">登录翼递WingGo，让无人机替你跑一趟。</p>
      </div>
    </section>

    <main class="auth-panel">
      <div class="auth-panel__head">
        <h2>欢迎回来</h2>
        <p>消费者点餐 · <a class="workspace-link" :href="workspaceEntry">商家与管理员入口 →</a></p>
      </div>

      <div v-if="notice === 'role'" class="auth-panel__notices">
        <p class="form-error" role="alert">
          <van-icon name="warning-o" />
          <span>商家与管理员请切换到工作台登录。</span>
        </p>
      </div>
      <div v-else-if="redirectTarget" class="auth-panel__notices">
        <p class="notice-strip">
          <van-icon name="info-o" />
          <span>请先登录，登录后将回到刚才的页面。</span>
        </p>
      </div>

      <form class="auth-form" novalidate @submit.prevent="onSubmit">
        <p v-if="formError" class="form-error" role="alert">
          <van-icon name="warning-o" />
          <span>{{ formError }}</span>
        </p>

        <div class="field">
          <label class="field__label" for="login-account">账号</label>
          <div class="field__control" :class="{ 'is-error': errors.account }">
            <van-icon name="user-o" class="field__icon" />
            <input
              id="login-account"
              v-model="account"
              type="text"
              name="username"
              autocomplete="username"
              autocapitalize="none"
              spellcheck="false"
              maxlength="30"
              placeholder="手机号 / 用户名"
              :aria-invalid="Boolean(errors.account)"
              @input="clearError('account')"
            />
          </div>
          <p v-if="errors.account" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.account }}
          </p>
        </div>

        <div class="field">
          <label class="field__label" for="login-password">密码</label>
          <div class="field__control" :class="{ 'is-error': errors.password }">
            <van-icon name="lock" class="field__icon" />
            <input
              id="login-password"
              v-model="password"
              :type="showPassword ? 'text' : 'password'"
              name="password"
              autocomplete="current-password"
              maxlength="32"
              placeholder="请输入密码"
              :aria-invalid="Boolean(errors.password)"
              @input="clearError('password')"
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
          <p v-if="errors.password" class="field__error" role="alert">
            <van-icon name="warning-o" />{{ errors.password }}
          </p>
        </div>

        <button
          type="submit"
          class="wg-btn wg-btn--primary wg-btn--lg wg-btn--block auth-form__submit"
          :disabled="loading"
          :aria-busy="loading"
        >
          <van-loading v-if="loading" size="18" color="currentColor" />
          <span>{{ loading ? '登录中…' : '登录' }}</span>
          <van-icon v-if="!loading" name="arrow" />
        </button>
      </form>

      <section class="demo-card" aria-label="演示账号">
        <div class="demo-card__top">
          <div class="demo-card__title">
            <span class="demo-card__tag">DEMO</span>
            <span>演示账号</span>
          </div>
          <button type="button" class="demo-card__fill" @click="fillDemo">
            <van-icon name="edit" /> 一键填入
          </button>
        </div>
        <div class="demo-card__creds">
          <span>账号 <code>{{ DEMO_ACCOUNT }}</code></span>
          <span>密码 <code>{{ DEMO_PASSWORD }}</code></span>
        </div>
        <p class="demo-card__note">商家与管理员请切换到工作台登录。</p>
      </section>

      <p class="auth-switch">还没有账号？<router-link :to="registerLink">立即注册</router-link></p>
      <p class="auth-foot">翼递WingGo · 教学演示原型｜支付与无人机配送均为模拟</p>
    </main>
  </div>
</template>
