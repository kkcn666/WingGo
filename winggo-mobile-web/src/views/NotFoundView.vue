<script setup lang="ts">
import { useRouter } from 'vue-router'
import BrandMark from '@/components/BrandMark.vue'

const router = useRouter()
</script>

<template>
  <div class="not-found page-x">
    <header class="not-found__top">
      <div class="not-found__brand">
        <BrandMark :size="38" />
        <span>翼递 <small>WingGo</small></span>
      </div>
    </header>

    <main class="not-found__main">
      <div class="not-found__art" aria-hidden="true">
        <span class="not-found__orbit"></span>
        <span class="not-found__orbit not-found__orbit--inner"></span>
        <span class="not-found__icon"><van-icon name="underway-o" /></span>
        <span class="not-found__code num">404</span>
      </div>
      <p class="eyebrow">LOST IN THE SKY</p>
      <h1>这片空域暂时没有航线</h1>
      <p class="not-found__desc">你访问的页面不存在，或已经被移出了配送范围。<br />回到首页，继续点一份热乎的。</p>
      <div class="not-found__actions">
        <button type="button" class="wg-btn wg-btn--primary wg-btn--lg" @click="router.replace('/home')">
          <van-icon name="wap-home-o" /> 回到首页
        </button>
        <button type="button" class="wg-btn wg-btn--ghost wg-btn--lg" @click="router.back()">返回上一页</button>
      </div>
    </main>

    <footer class="not-found__foot">翼递 WingGo · 校园低空外卖教学演示</footer>
  </div>
</template>

<style scoped>
.not-found {
  display: flex;
  flex-direction: column;
  min-height: 100dvh;
  background:
    radial-gradient(90% 55% at 50% 0%, rgba(14, 140, 130, 0.1), transparent 70%),
    var(--wg-bg);
}

.not-found__top {
  padding-top: 16px;
}

.not-found__brand {
  display: flex;
  align-items: center;
  gap: 9px;
  color: var(--wg-ink);
  font-size: 18px;
  font-weight: 800;
}

.not-found__brand small {
  margin-left: 2px;
  color: var(--wg-muted);
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.12em;
}

.not-found__main {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px 8px 40px;
  text-align: center;
}

.not-found__art {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 190px;
  height: 190px;
  margin-bottom: 22px;
}

.not-found__orbit {
  position: absolute;
  inset: 0;
  border: 1.5px dashed rgba(14, 140, 130, 0.28);
  border-radius: 50%;
  animation: wg-spin 36s linear infinite;
}

.not-found__orbit--inner {
  inset: 24px;
  border-style: solid;
  border-color: rgba(14, 140, 130, 0.1);
  animation-direction: reverse;
  animation-duration: 26s;
}

.not-found__icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 82px;
  height: 82px;
  border-radius: 28px;
  background: linear-gradient(145deg, #e7f7f4 0%, #ffffff 100%);
  color: var(--wg-primary);
  font-size: 38px;
  box-shadow: 0 18px 34px -18px rgba(8, 94, 86, 0.45);
}

.not-found__code {
  position: absolute;
  right: 2px;
  bottom: 10px;
  padding: 4px 10px;
  border-radius: 12px;
  background: var(--wg-ink);
  color: #ffd2ae;
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0.08em;
  box-shadow: 0 10px 20px -10px rgba(6, 42, 38, 0.5);
}

.not-found__main h1 {
  margin-top: 6px;
  color: var(--wg-ink);
  font-size: 22px;
  font-weight: 800;
  letter-spacing: -0.01em;
  line-height: 1.35;
}

.not-found__desc {
  margin-top: 8px;
  color: var(--wg-muted);
  font-size: 12.5px;
  line-height: 1.75;
}

.not-found__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 24px;
}

.not-found__actions .wg-btn {
  min-height: 48px;
  padding: 0 18px;
  font-size: 14px;
}

.not-found__foot {
  padding-bottom: calc(22px + env(safe-area-inset-bottom));
  color: var(--wg-faint);
  font-size: 10.5px;
  text-align: center;
}
</style>
