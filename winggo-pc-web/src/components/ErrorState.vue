<script setup lang="ts">
import { Refresh, WarningFilled } from '@element-plus/icons-vue'

/** 错误状态：说明原因 + 重试按钮（所有主数据区失败时都使用它，不用空白或假数据掩盖） */
withDefaults(
  defineProps<{
    title?: string
    message?: string
    retryText?: string
    compact?: boolean
    retrying?: boolean
  }>(),
  { title: '数据加载失败', message: '', retryText: '重新加载', compact: false, retrying: false },
)

defineEmits<{ (event: 'retry'): void }>()
</script>

<template>
  <div class="error-state" :class="{ 'is-compact': compact }" role="alert">
    <div class="err-icon" aria-hidden="true">
      <el-icon><WarningFilled /></el-icon>
    </div>
    <p class="err-title">{{ title }}</p>
    <p class="err-desc">{{ message || '请求没有成功返回，请检查网络连接或确认后端服务已启动。' }}</p>
    <el-button type="primary" plain :icon="Refresh" :loading="retrying" @click="$emit('retry')">
      {{ retryText }}
    </el-button>
  </div>
</template>

<style scoped>
.error-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  gap: 7px;
  padding: 46px 24px 50px;
}
.error-state.is-compact {
  padding: 24px 16px;
}
.err-icon {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 25px;
  color: var(--wg-rose-500);
  background: #fff1f3;
  margin-bottom: 5px;
}
.is-compact .err-icon {
  width: 42px;
  height: 42px;
  font-size: 20px;
  border-radius: 13px;
}
.err-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--wg-ink-800);
}
.err-desc {
  max-width: 420px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--wg-ink-500);
  margin-bottom: 8px;
  word-break: break-word;
}
</style>
