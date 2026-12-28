<script setup lang="ts">
import logo from '@branding/logo.png'
import LegalLinks from '@/components/LegalLinks.vue'
import UiIcon from '@/components/UiIcon.vue'
import { go } from './nav'

/** Kopf, Suche und Fuß, gleich für jede Website neben dem Spiel. `game` fehlt, solange das Spiel keine Adresse kennt. */
defineProps<{ name: string; game?: string | null; search?: string; imprint?: string; privacy?: string }>()
const words = defineModel<string>('words', { default: '' })
const find = () => { if (words.value.trim()) go(`/suche?q=${encodeURIComponent(words.value.trim())}`) }
</script>

<template>
  <header class="bar">
    <div class="wrap">
      <a class="brand" href="/" :aria-label="`Leitstelle-Live ${name}, Übersicht`"><img :src="logo" alt="Leitstelle-Live" /><span>{{ name }}</span></a>
      <form v-if="search" role="search" @submit.prevent="find"><input v-model="words" class="input" type="search" maxlength="100" :placeholder="search" :aria-label="search" /><button class="btn" aria-label="Suchen"><UiIcon name="search" :size="16" /></button></form>
      <div class="actions"><a v-if="game" class="btn btn-quiet game" :href="game" aria-label="Zum Spiel"><span class="wide">Zum </span>Spiel</a><slot name="actions" /></div>
    </div>
  </header>
  <main class="wrap"><slot /></main>
  <footer class="wrap foot muted">
    <span>Leitstelle-Live, die kostenlose Einsatz-Simulation im Browser</span>
    <template v-if="game"><a :href="`${game}/`">Spielen</a><a :href="`${game}/neuigkeiten`">Neuigkeiten</a></template>
    <LegalLinks outside :imprint="imprint" :privacy="privacy" />
    <slot name="foot" />
  </footer>
</template>

<style scoped>
.bar { position: sticky; top: 0; z-index: 5; background: #000; border-bottom: 1px solid var(--line); }
.bar .wrap { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 16px; padding-block: 8px; }
.brand { display: flex; align-items: center; gap: 10px; color: #fff; text-decoration: none; }
.brand + .actions { margin-left: auto; }
.brand img { height: 40px; mix-blend-mode: lighten; }
.brand span { font: 700 22px/1 var(--font-head); }
form { display: flex; flex: 1; gap: 4px; min-width: 180px; max-width: 420px; margin-left: auto; }
.btn :deep(svg) { vertical-align: -3px; }
main { min-height: 70vh; padding-block: 22px 40px; }
.foot { display: flex; flex-wrap: wrap; gap: 6px 18px; padding-block: 18px; border-top: 1px solid var(--line); font-size: 13px; }
.foot span { margin-right: auto; }
.foot :deep(a) { color: inherit; }
@media (max-width: 700px) {
  .brand img { height: 32px; }
  .wide { display: none; }
  .bar .wrap { column-gap: 8px; }
  form { order: 3; flex-basis: 100%; max-width: none; }
  .bar .actions { margin-left: auto; }
}
</style>
