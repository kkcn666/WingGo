<script setup lang="ts">
import { customerEntry } from '@/utils/customerEntry'
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  Aim,
  ArrowRight,
  CircleCheck,
  Clock,
  Compass,
  Cellphone,
  InfoFilled,
  Lock,
  Odometer,
  Position,
  Shop,
  User,
  WarningFilled,
} from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { getErrorMessage } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { resolvePostLoginTarget } from '@/utils/access'
import { readLastAccount, writeLastAccount } from '@/utils/session'

interface LoginForm {
  account: string
  password: string
}

interface DemoAccount {
  account: string
  phone: string
  title: string
  desc: string
  tag: string
  tone: 'teal' | 'sky' | 'amber'
  icon: 'admin' | 'approved' | 'pending'
}

/** 演示账号来自契约 §1 与 database/seed.sql，口令统一 WingGo@2026（不编造额外账号） */
const DEMO_ACCOUNTS: DemoAccount[] = [
  {
    account: 'admin',
    phone: '13900000000',
    title: '平台管理员',
    desc: '商家审核 · 调度派单 · 机队 · 看板',
    tag: 'ADMIN',
    tone: 'teal',
    icon: 'admin',
  },
  {
    account: 'merchant1',
    phone: '13900000001',
    title: '云栈轻食 · 东区店',
    desc: '已通过审核商家 · 接单 / 菜品 / 店铺',
    tag: 'MERCHANT',
    tone: 'sky',
    icon: 'approved',
  },
  {
    account: 'merchant2',
    phone: '13900000002',
    title: '巷口热卤 · 西区店',
    desc: '待审核商家 · 仅可查看店铺信息',
    tag: 'MERCHANT',
    tone: 'amber',
    icon: 'pending',
  },
]

const DEMO_PASSWORD = 'WingGo@2026'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const queryAccount = typeof route.query.account === 'string' ? route.query.account : ''
const form = reactive<LoginForm>({
  account: queryAccount || readLastAccount() || '',
  password: '',
})
const formRef = ref<FormInstance>()
const rules: FormRules<LoginForm> = {
  account: [{ required: true, message: '请输入用户名或手机号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入登录密码', trigger: 'blur' }],
}

const submitting = ref(false)
const errorMessage = ref('')
const customerNotice = ref(false)
const expiredNotice = computed(() => route.query.expired === '1' && !errorMessage.value && !customerNotice.value)

const activeDemo = computed(() => DEMO_ACCOUNTS.find((item) => item.account === form.account.trim())?.account || '')

function clearFeedback(): void {
  errorMessage.value = ''
  customerNotice.value = false
}

function fillDemo(item: DemoAccount): void {
  form.account = item.account
  form.password = DEMO_PASSWORD
  clearFeedback()
  formRef.value?.clearValidate()
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  clearFeedback()
  submitting.value = true
  try {
    const authData = await auth.login(
      { account: form.account.trim(), password: form.password },
      { silent: true },
    )
    const user = authData.user
    writeLastAccount(form.account.trim())

    // 消费者账号不允许进入 管理工作台：清理会话并引导至点餐平台
    if (user.role === 'CUSTOMER') {
      auth.clear()
      customerNotice.value = true
      errorMessage.value = ''
      return
    }

    ElMessage.success(user.role === 'ADMIN' ? '欢迎回来，调度员' : `欢迎回来，${user.merchantName || user.nickname || user.username}`)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    await router.replace(resolvePostLoginTarget(user, redirect))
  } catch (error) {
    errorMessage.value = getErrorMessage(error, '登录失败，请稍后重试')
    customerNotice.value = false
  } finally {
    submitting.value = false
  }
}

function goMobileEntry(): void {
  window.location.assign(customerEntry)
}
</script>

<template>
  <div class="login-page">
    <!-- 左侧品牌叙事区 -->
    <section class="login-hero" aria-label="翼递WingGo 平台介绍">
      <div class="hero-decor" aria-hidden="true">
        <div class="hero-grid"></div>
        <div class="hero-glow hero-glow-a"></div>
        <div class="hero-glow hero-glow-b"></div>
        <div class="hero-radar">
          <svg viewBox="0 0 560 560" fill="none">
            <defs>
              <radialGradient id="radar-sweep" cx="50%" cy="50%" r="50%">
                <stop offset="0" stop-color="#2dd4bf" stop-opacity=".2" />
                <stop offset="1" stop-color="#2dd4bf" stop-opacity="0" />
              </radialGradient>
            </defs>
            <circle cx="280" cy="280" r="256" stroke="#7dd3fc" stroke-opacity=".14" />
            <circle cx="280" cy="280" r="200" stroke="#7dd3fc" stroke-opacity=".12" stroke-dasharray="3 8" />
            <circle cx="280" cy="280" r="144" stroke="#7dd3fc" stroke-opacity=".12" />
            <circle cx="280" cy="280" r="86" stroke="#7dd3fc" stroke-opacity=".12" stroke-dasharray="2 7" />
            <circle cx="280" cy="280" r="230" fill="url(#radar-sweep)" />
            <path d="M280 280 L280 24" stroke="#7dd3fc" stroke-opacity=".14" />
            <path d="M280 280 L536 280" stroke="#7dd3fc" stroke-opacity=".12" />
            <path d="M280 280 L100 100" stroke="#7dd3fc" stroke-opacity=".1" />
            <g class="radar-orbit">
              <circle cx="280" cy="24" r="4" fill="#5eead4" opacity=".8" />
              <circle cx="536" cy="280" r="3" fill="#38bdf8" opacity=".8" />
              <circle cx="100" cy="100" r="2.5" fill="#5eead4" opacity=".65" />
            </g>
            <path
              d="M118 372C150 300 250 300 300 334C366 378 436 340 458 236"
              stroke="#5eead4"
              stroke-width="2"
              stroke-dasharray="3 10"
              stroke-linecap="round"
            />
            <circle cx="118" cy="372" r="6" fill="#0a213b" stroke="#5eead4" stroke-width="2.5" />
            <circle cx="458" cy="236" r="6" fill="#0a213b" stroke="#38bdf8" stroke-width="2.5" />
            <g transform="translate(300 334)">
              <circle r="24" fill="#5eead4" fill-opacity=".12" />
              <circle r="15" fill="#0d3a55" stroke="#5eead4" stroke-width="2" />
              <path d="M-7 0h14M0-7v14" stroke="#99f6e4" stroke-width="2" stroke-linecap="round" />
            </g>
          </svg>
        </div>
      </div>

      <div class="hero-top">
        <BrandMark variant="light" :size="44" />
      </div>

      <div class="hero-main">
        <div class="hero-kicker">
          <span class="live-dot"></span>
          <span>无人机外卖配送平台</span>
        </div>
        <h1 class="hero-title">
          让每一份热餐，<br />
          <span class="hero-title-accent">循翼而至。</span>
        </h1>
        <p class="hero-lead">
          从商家接单到无人机返航，<strong>每一步都能追踪。</strong>
        </p>

        <ul class="hero-features">
          <li class="hero-feature">
            <span class="hf-icon"><el-icon><Aim /></el-icon></span>
            <div class="hf-text">
              <span class="hf-title">智能派单</span>
              <span class="hf-desc">逐架校验电量与载重</span>
            </div>
          </li>
          <li class="hero-feature">
            <span class="hf-icon"><el-icon><Compass /></el-icon></span>
            <div class="hf-text">
              <span class="hf-title">全链路追踪</span>
              <span class="hf-desc">每 2 秒更新飞行轨迹</span>
            </div>
          </li>
          <li class="hero-feature">
            <span class="hf-icon"><el-icon><Position /></el-icon></span>
            <div class="hf-text">
              <span class="hf-title">异常处理</span>
              <span class="hf-desc">记录异常与处理进度</span>
            </div>
          </li>
        </ul>
      </div>

      <aside class="hero-trace" aria-hidden="true">
        <div class="trace-head">
          <span class="live-dot"></span>
          <span>模拟航线 · 调度链路</span>
          <span class="trace-badge">SIMULATION</span>
        </div>
        <ol class="trace-steps">
          <li>
            <span class="ts-icon"><el-icon><Shop /></el-icon></span>
            <span class="ts-text"><b>机巢</b><small>待命无人机 · 机巢启用校验</small></span>
          </li>
          <li>
            <span class="ts-icon"><el-icon><Clock /></el-icon></span>
            <span class="ts-text"><b>取餐点</b><small>装餐完成，无人机起飞</small></span>
          </li>
          <li class="is-live">
            <span class="ts-icon"><el-icon><Position /></el-icon></span>
            <span class="ts-text"><b>配送中</b><small>轨迹随手动推进逐点追加</small></span>
          </li>
          <li>
            <span class="ts-icon"><el-icon><CircleCheck /></el-icon></span>
            <span class="ts-text"><b>收货点 → 返航</b><small>确认送达 · 返航充电 · 恢复待命</small></span>
          </li>
        </ol>
        <div class="trace-foot">
          <span class="trace-foot-label">硬条件</span>
          <span class="trace-chip">状态待命</span>
          <span class="trace-chip">机巢启用</span>
          <span class="trace-chip">电量充足</span>
          <span class="trace-chip">载重足够</span>
        </div>
      </aside>

      <div class="hero-bottom">
        <div class="hero-stats">
          <div class="hero-stat"><b>3</b><span>座机巢</span></div>
          <div class="hero-stat"><b>7</b><span>架无人机</span></div>
          <div class="hero-stat"><b>5</b><span>个手动推进事件</span></div>
          <div class="hero-stat"><b>16</b><span>点模拟航线</span></div>
        </div>
        <p class="hero-foot">软件综合设计开发 · 课程答辩演示 · 2026</p>
      </div>
    </section>

    <!-- 右侧登录区 -->
    <section class="login-panel" aria-label="登录">
      <div class="login-card">
        <div class="lp-mobile-brand">
          <BrandMark variant="dark" :size="40" />
        </div>

        <div class="lp-head">
          <p class="lp-kicker">WINGGO WORKSPACE</p>
          <h2 class="lp-title">登录翼递WingGo工作台</h2>
          <p class="lp-sub">商家与管理员登录 · <a :href="customerEntry">切换至消费者点餐 →</a></p>
        </div>

        <div v-if="expiredNotice" class="login-alert is-info" role="status">
          <el-icon><InfoFilled /></el-icon>
          <span>登录状态已失效或需要重新验证，请重新登录后继续。</span>
        </div>
        <div v-if="errorMessage" class="login-alert is-error" role="alert">
          <el-icon><WarningFilled /></el-icon>
          <span>{{ errorMessage }}</span>
        </div>
        <div v-if="customerNotice" class="customer-notice" role="status">
          <div class="cn-head">
            <span class="cn-icon"><el-icon><Cellphone /></el-icon></span>
            <div>
              <p class="cn-title">这是消费者账号，请进入点餐平台</p>
              <p class="cn-desc">电脑和手机均可点餐、追踪配送与评价。</p>
            </div>
          </div>
          <div class="cn-actions">
            <el-button type="primary" size="small" @click="goMobileEntry">进入点餐平台</el-button>
            <el-button size="small" @click="clearFeedback">切换管理员 / 商家账号</el-button>
          </div>
        </div>

        <el-form ref="formRef" class="login-form" :model="form" :rules="rules" label-position="top" @submit.prevent="handleSubmit">
          <el-form-item label="账号" prop="account">
            <el-input
              v-model="form.account"
              size="large"
              placeholder="用户名或手机号，如 admin"
              :prefix-icon="User"
              autocomplete="username"
              clearable
              @input="clearFeedback"
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              size="large"
              type="password"
              placeholder="请输入登录密码"
              :prefix-icon="Lock"
              autocomplete="current-password"
              show-password
              @input="clearFeedback"
              @keyup.enter="handleSubmit"
            />
          </el-form-item>
          <el-button
            type="primary"
            size="large"
            class="login-submit"
            :loading="submitting"
            native-type="submit"
            @click="handleSubmit"
          >
            <template v-if="!submitting">
              <span>进入工作台</span>
              <el-icon class="submit-arrow"><ArrowRight /></el-icon>
            </template>
            <template v-else>正在验证账号…</template>
          </el-button>
        </el-form>

        <div class="demo-block">
          <div class="demo-head">
            <span class="demo-title">演示账号</span>
            <span class="demo-password">
              统一密码
              <code>{{ DEMO_PASSWORD }}</code>
            </span>
          </div>
          <div class="demo-list">
            <button
              v-for="item in DEMO_ACCOUNTS"
              :key="item.account"
              type="button"
              class="demo-item"
              :class="[`tone-${item.tone}`, { 'is-active': activeDemo === item.account }]"
              :title="`账号 ${item.account} · 手机号 ${item.phone}`"
              @click="fillDemo(item)"
            >
              <span class="demo-icon" aria-hidden="true">
                <el-icon v-if="item.icon === 'admin'"><Odometer /></el-icon>
                <el-icon v-else-if="item.icon === 'approved'"><Shop /></el-icon>
                <el-icon v-else><Clock /></el-icon>
              </span>
              <span class="demo-text">
                <span class="demo-name">{{ item.title }}</span>
                <span class="demo-desc">{{ item.desc }}</span>
              </span>
              <span class="demo-account mono">{{ item.account }}</span>
            </button>
          </div>
          <p class="demo-tip">选择演示账号即可自动填入账号与密码。</p>
        </div>

        <div class="consumer-hint">
          <el-icon><Cellphone /></el-icon>
          <span>电脑和手机均可使用工作台</span>
        </div>

        <p class="lp-foot">教学演示环境 · 飞行与支付均为模拟，不连接真实无人机。</p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1.06fr) minmax(480px, 0.94fr);
  background: #f4f7fa;
}

/* ------------------------------ 左侧 Hero ------------------------------ */
.login-hero {
  position: relative;
  min-height: 100vh;
  padding: 40px 56px 34px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  color: #e6f2fb;
  background:
    radial-gradient(900px 600px at 86% 8%, rgba(20, 184, 166, 0.22), transparent 62%),
    radial-gradient(760px 520px at 4% 96%, rgba(14, 165, 233, 0.17), transparent 62%),
    linear-gradient(145deg, #06182c 0%, #0a213b 46%, #0c304d 100%);
}
.hero-decor {
  position: absolute;
  inset: 0;
  pointer-events: none;
  overflow: hidden;
}
.hero-grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148, 200, 225, 0.055) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148, 200, 225, 0.055) 1px, transparent 1px);
  background-size: 54px 54px;
  mask-image: radial-gradient(80% 75% at 55% 40%, #000 20%, transparent 100%);
}
.hero-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(8px);
}
.hero-glow-a {
  width: 460px;
  height: 460px;
  right: -160px;
  top: -130px;
  background: radial-gradient(circle, rgba(45, 212, 191, 0.22), transparent 68%);
}
.hero-glow-b {
  width: 420px;
  height: 420px;
  left: -180px;
  bottom: -160px;
  background: radial-gradient(circle, rgba(56, 189, 248, 0.16), transparent 68%);
}
.hero-radar {
  position: absolute;
  right: -150px;
  top: 84px;
  width: 600px;
  height: 600px;
  opacity: 0.85;
}
.hero-radar svg {
  width: 100%;
  height: 100%;
  display: block;
}
.radar-orbit {
  transform-origin: 280px 280px;
  animation: wg-spin 46s linear infinite;
}

.hero-top {
  position: relative;
  z-index: 2;
}
.hero-main {
  position: relative;
  z-index: 2;
  margin-top: auto;
  padding-top: 44px;
  max-width: 560px;
}
.hero-kicker {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 13px 6px 11px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: #a7f3ea;
  background: rgba(45, 212, 191, 0.1);
  border: 1px solid rgba(94, 234, 212, 0.2);
  backdrop-filter: blur(6px);
}
.hero-title {
  margin-top: 22px;
  font-family: var(--wg-font-display);
  font-size: clamp(38px, 4.1vw, 56px);
  font-weight: 720;
  line-height: 1.2;
  letter-spacing: 0;
  color: #f4fbff;
}
.hero-title-accent {
  background: linear-gradient(96deg, #5eead4 4%, #38bdf8 62%, #7dd3fc 100%);
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
  color: transparent;
}
.hero-lead {
  margin-top: 20px;
  max-width: 470px;
  font-size: 16px;
  line-height: 1.85;
  color: #d6e9f5;
}
.hero-lead strong {
  color: #e8fbf7;
  font-weight: 600;
}
.hero-features {
  margin-top: 30px;
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
  max-width: 560px;
}
.hero-feature {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 13px 13px 12px;
  border-radius: 15px;
  background: rgba(255, 255, 255, 0.045);
  border: 1px solid rgba(255, 255, 255, 0.075);
  backdrop-filter: blur(8px);
}
.hf-icon {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: #99f6e4;
  background: rgba(45, 212, 191, 0.14);
}
.hf-text {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.hf-title {
  font-size: 14px;
  font-weight: 650;
  color: #f0fbff;
  letter-spacing: 0.01em;
}
.hf-desc {
  font-size: 12px;
  line-height: 1.6;
  color: #bed6e7;
}

.hero-trace {
  position: absolute;
  z-index: 3;
  right: 42px;
  top: 50%;
  transform: translateY(-38%);
  width: 286px;
  padding: 16px 16px 14px;
  border-radius: 20px;
  background: linear-gradient(155deg, rgba(12, 44, 69, 0.82), rgba(8, 30, 51, 0.72));
  border: 1px solid rgba(125, 211, 252, 0.18);
  box-shadow: 0 34px 70px -32px rgba(2, 12, 24, 0.8);
  backdrop-filter: blur(14px);
}
.trace-head {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 650;
  color: #e2f5fd;
  letter-spacing: 0.02em;
}
.trace-badge {
  margin-left: auto;
  font-size: 8px;
  font-weight: 700;
  letter-spacing: 0.12em;
  color: #99f6e4;
  padding: 2px 6px;
  border-radius: 5px;
  background: rgba(45, 212, 191, 0.12);
  border: 1px solid rgba(94, 234, 212, 0.18);
}
.trace-steps {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.trace-steps li {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 8px;
  border-radius: 11px;
}
.trace-steps li + li::before {
  content: '';
  position: absolute;
  left: 24px;
  top: -6px;
  height: 12px;
  border-left: 1.5px dashed rgba(125, 211, 252, 0.28);
}
.trace-steps li.is-live {
  background: rgba(45, 212, 191, 0.09);
}
.ts-icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  color: #a5f3ec;
  background: rgba(45, 212, 191, 0.13);
  border: 1px solid rgba(94, 234, 212, 0.14);
}
.ts-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.ts-text b {
  font-size: 14px;
  font-weight: 650;
  color: #edfaff;
}
.ts-text small {
  font-size: 12px;
  color: rgba(186, 217, 236, 0.54);
  line-height: 1.5;
}
.trace-foot {
  margin-top: 12px;
  padding-top: 11px;
  border-top: 1px solid rgba(148, 200, 225, 0.12);
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
}
.trace-foot-label {
  font-size: 12px;
  color: rgba(186, 217, 236, 0.46);
  margin-right: 2px;
}
.trace-chip {
  padding: 1.5px 7px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: rgba(191, 240, 232, 0.86);
  background: rgba(45, 212, 191, 0.1);
  border: 1px solid rgba(94, 234, 212, 0.14);
}

.hero-bottom {
  position: relative;
  z-index: 2;
  margin-top: auto;
  padding-top: 38px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.hero-stats {
  display: flex;
  gap: 26px;
  flex-wrap: wrap;
}
.hero-stat {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.hero-stat b {
  font-family: var(--wg-font-display);
  font-size: 21px;
  font-weight: 720;
  letter-spacing: 0;
  color: #f2fbff;
}
.hero-stat span {
  font-size: 12px;
  color: #bed6e7;
}
.hero-foot {
  font-size: 12px;
  letter-spacing: 0.12em;
  color: #9bbbd3;
}

/* ------------------------------ 右侧登录卡 ------------------------------ */
.login-panel {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 48px;
  background:
    radial-gradient(640px 420px at 100% 0%, rgba(20, 184, 166, 0.09), transparent 62%),
    radial-gradient(560px 420px at 0% 100%, rgba(56, 189, 248, 0.07), transparent 60%),
    #f5f8fb;
}
.login-card {
  width: min(100%, 480px);
  padding: 34px 34px 26px;
  border-radius: 26px;
  background: rgba(255, 255, 255, 0.94);
  border: 1px solid rgba(255, 255, 255, 0.9);
  box-shadow:
    0 1px 0 rgba(255, 255, 255, 0.9) inset,
    0 46px 90px -52px rgba(8, 28, 52, 0.48);
  backdrop-filter: blur(10px);
}
.lp-mobile-brand {
  display: none;
  margin-bottom: 22px;
}
.lp-kicker {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.18em;
  color: var(--wg-teal-700);
}
.lp-title {
  margin-top: 8px;
  font-family: var(--wg-font-display);
  font-size: 26px;
  font-weight: 720;
  letter-spacing: 0;
  color: var(--wg-ink-900);
  line-height: 1.3;
}
.lp-sub {
  margin-top: 8px;
  font-size: 14px;
  line-height: 1.65;
  color: var(--wg-ink-500);
}
.login-alert {
  margin-top: 16px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 12px;
  font-size: 14px;
  line-height: 1.6;
}
.login-alert .el-icon {
  flex: none;
  font-size: 15px;
  margin-top: 1px;
}
.login-alert.is-error {
  background: #fff1f3;
  border: 1px solid #fbd5db;
  color: #a5142f;
}
.login-alert.is-info {
  background: #eef8fb;
  border: 1px solid #d3edf4;
  color: #17607a;
}
.customer-notice {
  margin-top: 16px;
  padding: 13px 14px;
  border-radius: 14px;
  background: #f2f9fd;
  border: 1px solid #cfe8f3;
}
.cn-head {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}
.cn-icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: #0369a1;
  background: #e0f2fe;
}
.cn-title {
  font-size: 14px;
  font-weight: 700;
  color: #103d56;
}
.cn-desc {
  margin-top: 3px;
  font-size: 13px;
  line-height: 1.65;
  color: #3c6479;
}
.cn-desc code,
.consumer-hint code,
.demo-password code {
  font-family: var(--wg-font-mono);
  font-size: 13px;
  padding: 1px 5px;
  border-radius: 5px;
  background: rgba(13, 148, 136, 0.09);
  color: var(--wg-teal-800);
}
.cn-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 11px;
  padding-left: 42px;
}

.login-form {
  margin-top: 20px;
}
.login-form :deep(.el-form-item) {
  margin-bottom: 15px;
}
.login-form :deep(.el-form-item__label) {
  font-size: 14px;
  color: #3c546c;
  padding-bottom: 5px !important;
}
.login-form :deep(.el-input__wrapper) {
  border-radius: 12px;
  padding: 3px 13px;
  min-height: 46px;
  background: #fbfdfe;
}
.login-form :deep(.el-input__inner) {
  font-size: 14px;
}
.login-form :deep(.el-input__prefix) {
  color: var(--wg-ink-400);
  font-size: 16px;
}
.login-submit {
  width: 100%;
  height: 48px !important;
  margin-top: 4px;
  border-radius: 13px !important;
  font-size: 16px !important;
  letter-spacing: 0.04em;
}
.submit-arrow {
  margin-left: 6px;
  font-size: 15px;
  transition: transform 0.2s ease;
}
.login-submit:hover .submit-arrow {
  transform: translateX(3px);
}

.demo-block {
  margin-top: 22px;
  padding-top: 18px;
  border-top: 1px dashed #e3ebf3;
}
.demo-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.demo-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--wg-ink-700);
  letter-spacing: 0.02em;
}
.demo-password {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: var(--wg-ink-500);
}
.demo-list {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.demo-item {
  --demo-accent: #0d9488;
  --demo-soft: rgba(13, 148, 136, 0.11);
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 10px;
  border-radius: 13px;
  border: 1px solid #e8eef5;
  background: #fbfdfe;
  cursor: pointer;
  text-align: left;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
}
.demo-item:hover {
  border-color: #bfe3df;
  background: #fff;
  box-shadow: 0 12px 24px -20px rgba(13, 148, 136, 0.6);
  transform: translateY(-1px);
}
.demo-item.is-active {
  border-color: #79cfc5;
  background: #f2fbfa;
  box-shadow: 0 0 0 3px rgba(20, 184, 166, 0.09);
}
.demo-item.tone-sky {
  --demo-accent: #0284c7;
  --demo-soft: rgba(14, 165, 233, 0.12);
}
.demo-item.tone-amber {
  --demo-accent: #d97706;
  --demo-soft: rgba(245, 158, 11, 0.14);
}
.demo-icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: var(--demo-accent);
  background: var(--demo-soft);
}
.demo-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.demo-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.demo-desc {
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.demo-account {
  flex: none;
  padding: 2px 7px;
  border-radius: 7px;
  font-size: 12px;
  font-weight: 600;
  color: var(--wg-ink-600);
  background: #eef4f8;
  border: 1px solid #e5edf4;
}
.demo-item.is-active .demo-account {
  color: var(--wg-teal-800);
  background: #dcf5f2;
  border-color: #b9e6e1;
}
.demo-tip {
  margin-top: 9px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--wg-ink-400);
}

.consumer-hint {
  margin-top: 16px;
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 9px 11px;
  border-radius: 11px;
  background: #f5f9fc;
  border: 1px dashed #d8e5ef;
  font-size: 13px;
  line-height: 1.55;
  color: var(--wg-ink-600);
}
.consumer-hint .el-icon {
  flex: none;
  color: var(--wg-teal-600);
  font-size: 14px;
}
.lp-foot {
  margin-top: 14px;
  font-size: 12px;
  line-height: 1.65;
  color: var(--wg-ink-400);
  text-align: center;
}

/* ------------------------------ 响应式 ------------------------------ */
@media (max-width: 1760px) {
  .hero-trace {
    display: none;
  }
}
@media (max-width: 1380px) {
  .login-hero {
    padding: 36px 44px 30px;
  }
}
@media (max-width: 1120px) {
  .login-page {
    grid-template-columns: minmax(0, 0.88fr) minmax(440px, 1.12fr);
  }
  .hero-features {
    grid-template-columns: 1fr;
    max-width: 330px;
  }
  .hero-feature {
    flex-direction: row;
    align-items: center;
    padding: 9px 11px;
  }
  .hero-stat:nth-child(n + 4) {
    display: none;
  }
}
@media (max-width: 960px) {
  .login-page {
    display: block;
    background:
      radial-gradient(700px 420px at 90% 0%, rgba(20, 184, 166, 0.12), transparent 62%),
      radial-gradient(600px 380px at 0% 100%, rgba(56, 189, 248, 0.1), transparent 60%),
      #f4f7fa;
  }
  .login-hero {
    display: none;
  }
  .login-panel {
    min-height: 100vh;
    padding: 28px 20px;
    background: transparent;
  }
  .login-card {
    padding: 28px 24px 22px;
  }
  .lp-mobile-brand {
    display: block;
  }
}
@media (max-width: 480px) {
  .login-panel {
    padding: 14px 10px;
    align-items: flex-start;
  }
  .login-card {
    padding: 22px 16px 18px;
    border-radius: 20px;
  }
  .lp-title {
    font-size: 23px;
  }
  .cn-actions {
    padding-left: 0;
  }
}
.lp-sub a { color: #08776e; font-weight: 600; }
</style>
