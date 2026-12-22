<script setup lang="ts">
import { computed } from 'vue'
import type { TimelineItemVO } from '@/types/api'
import { formatShortDateTime } from '@/utils/format'
import { operatorRoleLabel, timelineEventLabel } from '@/utils/orderStatus'

/** 订单时间线：使用后端 timeline（按到达状态的事件），最新事件置顶并高亮。 */
const props = defineProps<{ items: TimelineItemVO[] }>()

const rows = computed(() => [...(props.items ?? [])].reverse())
</script>

<template>
  <ol v-if="rows.length" class="timeline" aria-label="订单状态时间线">
    <li
      v-for="(item, index) in rows"
      :key="`${item.event}-${item.time}-${index}`"
      class="timeline__item"
      :class="{ 'is-latest': index === 0 }"
    >
      <div class="timeline__rail" aria-hidden="true">
        <span class="timeline__dot"></span>
        <span v-if="index < rows.length - 1" class="timeline__line"></span>
      </div>
      <div class="timeline__content">
        <div class="timeline__head">
          <h4 class="timeline__title">{{ timelineEventLabel(item.event, item.statusLabel) }}</h4>
          <time class="timeline__time num">{{ formatShortDateTime(item.time) }}</time>
        </div>
        <p v-if="item.remark" class="timeline__remark">{{ item.remark }}</p>
        <p class="timeline__meta">
          <span v-if="item.operatorRole">{{ operatorRoleLabel(item.operatorRole) }}操作</span>
          <span v-if="index === 0" class="timeline__latest">最新</span>
        </p>
      </div>
    </li>
  </ol>
  <p v-else class="timeline__empty">暂无状态记录，稍后会自动刷新。</p>
</template>

<style scoped>
.timeline {
  display: flex;
  flex-direction: column;
}

.timeline__item {
  display: flex;
  gap: 10px;
}

.timeline__rail {
  position: relative;
  display: flex;
  flex: 0 0 16px;
  flex-direction: column;
  align-items: center;
  width: 16px;
}

.timeline__dot {
  position: relative;
  z-index: 1;
  width: 9px;
  height: 9px;
  margin-top: 6px;
  border: 2px solid #cfdedb;
  border-radius: 50%;
  background: #ffffff;
  box-sizing: content-box;
  transition:
    background-color 0.25s ease,
    border-color 0.25s ease;
}

.timeline__line {
  flex: 1;
  width: 1.5px;
  margin: 3px 0 0;
  border-radius: 2px;
  background: repeating-linear-gradient(180deg, #d8e6e3 0 4px, transparent 4px 8px);
}

.timeline__item.is-latest .timeline__dot {
  border-color: var(--wg-accent);
  background: var(--wg-accent);
  box-shadow: 0 0 0 4px rgba(255, 122, 61, 0.14);
}

.timeline__content {
  flex: 1;
  min-width: 0;
  padding-bottom: 16px;
}

.timeline__item:last-child .timeline__content {
  padding-bottom: 0;
}

.timeline__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.timeline__title {
  color: var(--wg-text);
  font-size: 13.5px;
  font-weight: 650;
  line-height: 1.45;
}

.timeline__item.is-latest .timeline__title {
  color: var(--wg-ink);
  font-weight: 750;
}

.timeline__time {
  flex: 0 0 auto;
  color: var(--wg-faint);
  font-size: 12px;
  line-height: 1.4;
  white-space: nowrap;
}

.timeline__remark {
  margin-top: 3px;
  padding: 7px 10px;
  border-left: 2px solid rgba(14, 140, 130, 0.28);
  border-radius: 0 9px 9px 0;
  background: #f7faf9;
  color: var(--wg-muted);
  font-size: 13px;
  line-height: 1.55;
  word-break: break-word;
}

.timeline__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
  color: var(--wg-faint);
  font-size: 12px;
  line-height: 1.4;
}

.timeline__latest {
  display: inline-flex;
  align-items: center;
  height: 17px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--wg-accent-soft);
  color: var(--wg-accent-strong);
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
}

.timeline__empty {
  padding: 6px 0 2px;
  color: var(--wg-muted);
  font-size: 12.5px;
  line-height: 1.6;
}
</style>
