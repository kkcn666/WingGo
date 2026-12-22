import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import CheckBox from '@/components/CheckBox.vue'
import OrderStatusTag from '@/components/OrderStatusTag.vue'
import PriceText from '@/components/PriceText.vue'
import SafeImage from '@/components/SafeImage.vue'
import StarRating from '@/components/StarRating.vue'

describe('StarRating 星级评分', () => {
  it('可编辑模式渲染 5 颗星，点击第 3 颗触发 update:modelValue=3', async () => {
    const wrapper = mount(StarRating, { props: { modelValue: 5, showLabel: true } })
    const buttons = wrapper.findAll('.stars__btn')
    expect(buttons).toHaveLength(5)
    expect(wrapper.find('.stars__label').text()).toBe('非常满意')

    await buttons[2].trigger('click')
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual([3])
    expect(buttons[2].attributes('aria-checked')).toBe('false')
    expect(buttons[4].attributes('aria-checked')).toBe('true')
  })

  it('只读模式不渲染按钮，并通过 aria-label 描述评分', () => {
    const wrapper = mount(StarRating, { props: { modelValue: 4, readonly: true } })
    expect(wrapper.findAll('.stars__btn')).toHaveLength(0)
    expect(wrapper.find('.stars--readonly').attributes('aria-label')).toBe('评分 4 星，比较满意')
    expect(wrapper.findAll('.stars--readonly .van-icon')).toHaveLength(5)
  })
})

describe('CheckBox 复选 / 半选', () => {
  it('点击切换并抛出事件，支持半选 aria-checked=mixed', async () => {
    const wrapper = mount(CheckBox, { props: { modelValue: false, label: '全选' } })
    expect(wrapper.attributes('role')).toBe('checkbox')
    expect(wrapper.attributes('aria-checked')).toBe('false')
    await wrapper.trigger('click')
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual([true])

    const partial = mount(CheckBox, { props: { modelValue: false, indeterminate: true, label: '全选' } })
    expect(partial.attributes('aria-checked')).toBe('mixed')
    await partial.trigger('click')
    expect(partial.emitted('update:modelValue')?.[0]).toEqual([true])
  })

  it('禁用状态不抛事件', async () => {
    const wrapper = mount(CheckBox, { props: { modelValue: false, disabled: true } })
    await wrapper.trigger('click')
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
  })
})

describe('PriceText / OrderStatusTag 展示', () => {
  it('价格拆分整数与小数，并附带可读 aria-label', () => {
    const wrapper = mount(PriceText, { props: { value: 1234.5, size: 'xl' } })
    expect(wrapper.find('.price__int').text()).toBe('1,234')
    expect(wrapper.find('.price__dec').text()).toBe('.50')
    expect(wrapper.attributes('aria-label')).toBe('¥1,234.50 元')
    expect(wrapper.classes()).toContain('price--xl')
  })

  it('订单状态标签优先使用后端 statusLabel，并按状态取色调 class', () => {
    const active = mount(OrderStatusTag, { props: { status: 'DELIVERING', label: '配送中' } })
    expect(active.text()).toBe('配送中')
    expect(active.classes()).toContain('status-tag--progress')

    const cancelled = mount(OrderStatusTag, { props: { status: 'CANCELLED', size: 'sm' } })
    expect(cancelled.text()).toBe('已取消')
    expect(cancelled.classes()).toContain('status-tag--muted')
    expect(cancelled.classes()).toContain('status-tag--sm')

    const exception = mount(OrderStatusTag, { props: { status: 'EXCEPTION' } })
    expect(exception.classes()).toContain('status-tag--danger')
  })
})

describe('SafeImage 本地占位图与失败兜底', () => {
  it('空 src 直接展示占位；加载失败后回退到 CSS 占位', async () => {
    const empty = mount(SafeImage, { props: { src: '', alt: '空图' } })
    expect(empty.find('img').exists()).toBe(false)
    expect(empty.find('.safe-img__fallback').exists()).toBe(true)
    expect(empty.find('.safe-img__fallback').attributes('aria-label')).toBe('空图')

    const broken = mount(SafeImage, { props: { src: '/images/not-exist.svg', alt: '不存在的图' } })
    expect(broken.find('img').exists()).toBe(true)
    await broken.find('img').trigger('error')
    expect(broken.find('img').exists()).toBe(false)
    expect(broken.find('.safe-img__fallback').exists()).toBe(true)
    expect(broken.classes()).toContain('is-failed')
  })

  it('正常 src 解析为站内 /images 路径，加载成功后标记 is-loaded', async () => {
    const wrapper = mount(SafeImage, { props: { src: '/images/dish-01.svg', alt: '香煎鸡胸能量碗' } })
    const img = wrapper.find('img')
    expect(img.attributes('src')).toBe('/images/dish-01.svg')
    expect(img.attributes('alt')).toBe('香煎鸡胸能量碗')
    await img.trigger('load')
    expect(wrapper.classes()).toContain('is-loaded')
  })
})
