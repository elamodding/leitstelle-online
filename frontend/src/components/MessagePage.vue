<script setup lang="ts">
import logo from '@branding/logo.png'
import { useGame } from '@/game'
import HeartbeatLine from './HeartbeatLine.vue'

defineProps<{ title: string; retry?: boolean }>()
const game = useGame()
</script>

<template>
  <main class="page">
    <img :src="logo" alt="Leitstelle-Live" />
    <HeartbeatLine v-if="!retry" animated class="beat" />
    <h1>{{ title }}</h1>
    <p class="muted"><slot /></p>
    <button v-if="retry" class="btn btn-primary" @click="game.start">Erneut versuchen</button>
  </main>
</template>

<style scoped>
.page { height: 100%; display: grid; place-content: center; justify-items: center; gap: 14px; padding: 20px; text-align: center; }
img { mix-blend-mode: lighten; width: min(460px, 90vw); }
.beat { width: min(300px, 70vw); }
h1 { font-size: 20px; }
</style>
