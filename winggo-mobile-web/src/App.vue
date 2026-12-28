<script setup lang="ts">
import { useRoute } from 'vue-router'
import BottomTabbar from '@/components/BottomTabbar.vue'

const route = useRoute()
</script>

<template>
  <div class="app-shell">
    <BottomTabbar v-if="route.meta.tab" />
    <router-view v-slot="{ Component }">
      <!-- 仅缓存首页：从菜品详情返回时保留商家 / 分类 / 搜索关键词与滚动位置 -->
      <keep-alive :include="['HomeView']">
        <component :is="Component" />
      </keep-alive>
    </router-view>
  </div>
</template>
