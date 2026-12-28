<script setup lang="ts">
import { RouterView } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import WingAssistant from '../../winggo-assistant/WingAssistant.vue'
const auth = useAuthStore()
</script>

<template>
  <WingAssistant :key="auth.token" :token="auth.token" :uid="auth.user?.id" :role="auth.user?.role" portal="winggo-pc-web" />
  <RouterView />
</template>
