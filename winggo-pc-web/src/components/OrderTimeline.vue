<script setup lang="ts">
import { Clock } from '@element-plus/icons-vue'
import type { TimelineItemVO } from '@/api/types'
import StatusTag from './StatusTag.vue'
import { OPERATOR_ROLE_LABELS, ORDER_EVENT_LABELS } from '@/utils/constants'
import { formatDateTime } from '@/utils/format'

/** 订单状态时间线：数据来自订单详情 / 追踪接口的 timeline（status_transition_log），不自造节点 */
withDefaults(
  defineProps<{
    items: TimelineItemVO[]
    compact?: boolean
  }>(),
  { compact: false },
)

function eventTitle(item: TimelineItemVO): string {
  return ORDER_EVENT_LABELS[item.event] || item.statusLabel || '状态更新'
}

function operatorText(role: string | null | undefined): string {
  if (!role) return ''
  return OPERATOR_ROLE_LABELS[role] || role
}
</script>

<template>
  <div class="order-timeline" :class="{ 'is-compact': compact }">
    <ol v-if="items.length" class="tl-list">
      <li v-for="(item, index) in items" :key="`${item.event}-${item.time}-${index}`" class="tl-item" :class="{ 'is-latest': index === items.length - 1 }">
        <span class="tl-rail" aria-hidden="true">
          <i class="tl-dot"></i>
          <i v-if="index < items.length - 1" class="tl-line"></i>
        </span>
        <div class="tl-body">
          <div class="tl-top">
            <span class="tl-title">{{ eventTitle(item) }}</span>
            <StatusTag kind="order" :value="item.status" :label="item.statusLabel" size="sm" :dot="false" />
          </div>
          <div class="tl-meta">
            <el-icon><Clock /></el-icon>
            <span class="num">{{ formatDateTime(item.time, 'full') }}</span>
            <template v-if="operatorText(item.operatorRole)">
              <span class="tl-sep">·</span>
              <span>{{ operatorText(item.operatorRole) }}操作</span>
            </template>
          </div>
          <p v-if="item.remark" class="tl-remark">{{ item.remark }}</p>
        </div>
      </li>
    </ol>
    <div v-else class="tl-empty">暂无状态流转记录</div>
  </div>
</template>

<style scoped>
.tl-list {
  display: flex;
  flex-direction: column;
}
.tl-item {
  display: flex;
  gap: 12px;
  min-width: 0;
}
.tl-rail {
  position: relative;
  flex: none;
  width: 14px;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-top: 5px;
}
.tl-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #fff;
  border: 2px solid #b6cad9;
  flex: none;
  z-index: 1;
  transition: all 0.2s ease;
}
.tl-line {
  flex: 1;
  width: 1.5px;
  background: linear-gradient(180deg, #d5e3ee, #e9f1f6);
  margin: 3px 0;
  min-height: 18px;
}
.tl-item.is-latest .tl-dot {
  border-color: var(--wg-teal-500);
  background: var(--wg-teal-500);
  box-shadow: 0 0 0 4px rgba(20, 184, 166, 0.14);
}
.tl-body {
  flex: 1;
  min-width: 0;
  padding-bottom: 18px;
}
.tl-item:last-child .tl-body {
  padding-bottom: 2px;
}
.tl-top {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.tl-title {
  font-size: 13.5px;
  font-weight: 650;
  color: var(--wg-ink-800);
  line-height: 1.5;
}
.tl-item.is-latest .tl-title {
  color: var(--wg-ink-900);
}
.tl-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 3px;
  font-size: 12px;
  color: var(--wg-ink-500);
  line-height: 1.5;
}
.tl-meta .el-icon {
  font-size: 12px;
  margin-right: 1px;
}
.tl-sep {
  margin: 0 2px;
  color: var(--wg-ink-300);
}
.tl-remark {
  margin-top: 7px;
  padding: 7px 10px;
  border-radius: 9px;
  background: #f6f9fc;
  border: 1px solid #edf2f7;
  font-size: 12.5px;
  color: var(--wg-ink-600);
  line-height: 1.6;
  word-break: break-word;
}
.tl-empty {
  padding: 18px 0;
  text-align: center;
  font-size: 12.5px;
  color: var(--wg-ink-400);
}
.is-compact .tl-body {
  padding-bottom: 13px;
}
.is-compact .tl-title {
  font-size: 13px;
}
</style>
