<script setup lang="ts">
import { computed } from 'vue'
import { formatMoney, toNumber } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    value: number | string | null | undefined
    size?: 'sm' | 'md' | 'lg' | 'xl'
    tone?: 'accent' | 'ink' | 'light'
  }>(),
  { size: 'md', tone: 'accent' },
)

const parts = computed(() => {
  const fixed = Math.abs(toNumber(props.value)).toFixed(2)
  const [intPart, decPart] = fixed.split('.')
  return {
    int: intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ','),
    dec: decPart,
  }
})

const ariaLabel = computed(() => formatMoney(props.value) + ' 元')
</script>

<template>
  <span class="price" :class="[`price--${props.size}`, `price--${props.tone}`]" :aria-label="ariaLabel">
    <span class="price__symbol" aria-hidden="true">¥</span>
    <span class="price__int" aria-hidden="true">{{ parts.int }}</span>
    <span class="price__dec" aria-hidden="true">.{{ parts.dec }}</span>
  </span>
</template>

<style scoped>
.price {
  display: inline-flex;
  align-items: baseline;
  color: var(--wg-accent-strong);
  font-family: var(--wg-font-num);
  font-variant-numeric: tabular-nums;
  font-weight: 800;
  line-height: 1;
  letter-spacing: -0.01em;
  white-space: nowrap;
}

.price--ink {
  color: var(--wg-ink);
}

.price--light {
  color: #ffffff;
}

.price__symbol {
  margin-right: 1.5px;
  font-size: 0.62em;
  font-weight: 700;
}

.price__dec {
  font-size: 0.68em;
  font-weight: 750;
}

.price--sm {
  font-size: 13px;
}

.price--md {
  font-size: 18px;
}

.price--lg {
  font-size: 23px;
}

.price--xl {
  font-size: 29px;
}
</style>
