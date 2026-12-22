<script setup lang="ts">
import { computed } from 'vue'
import { PAGE_SIZE_OPTIONS } from '@/utils/constants'

/** 分页条：统一“共 N 条”信息与页码/每页条数切换 */
const props = withDefaults(
  defineProps<{
    page: number
    size: number
    total: number
    pageSizes?: number[]
    unit?: string
  }>(),
  { pageSizes: () => PAGE_SIZE_OPTIONS, unit: '条' },
)

const emit = defineEmits<{
  (event: 'update:page', value: number): void
  (event: 'update:size', value: number): void
  (event: 'change', payload: { page: number; size: number }): void
}>()

const rangeText = computed(() => {
  if (props.total <= 0) return `共 0 ${props.unit}`
  const from = (props.page - 1) * props.size + 1
  const to = Math.min(props.total, props.page * props.size)
  return `第 ${from}–${to} 条 / 共 ${props.total} ${props.unit}`
})

function handlePage(page: number): void {
  emit('update:page', page)
  emit('change', { page, size: props.size })
}

function handleSize(size: number): void {
  emit('update:size', size)
  emit('update:page', 1)
  emit('change', { page: 1, size })
}
</script>

<template>
  <div v-if="total > 0" class="pager-row">
    <span class="pager-info">{{ rangeText }}</span>
    <el-pagination
      background
      layout="prev, pager, next, sizes"
      :current-page="page"
      :page-size="size"
      :page-sizes="pageSizes"
      :total="total"
      :pager-count="5"
      @current-change="handlePage"
      @size-change="handleSize"
    />
  </div>
</template>
