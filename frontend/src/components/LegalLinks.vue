<script lang="ts">
import { ref } from 'vue'
import { request } from '@/lib/api'

/** Einmal je Besuch geladen, egal an wie vielen Stellen die Links stehen. */
const links = ref<{ imprint?: string; privacy?: string }>({})
let loading: Promise<void> | undefined
const load = () => (loading ??= request<typeof links.value>('GET', '/api/v1/site/legal').then((found) => { links.value = found }, () => { loading = undefined }))
</script>

<script setup lang="ts">
/** Impressum und Datenschutzerklärung. Zeigt nur, was der Owner veröffentlicht hat. `imprint` und `privacy` springen ein, solange das Spiel selbst keine Seite hat. */
defineProps<{ imprint?: string; privacy?: string }>()
void load()
</script>

<template>
  <a v-if="links.imprint || imprint" :href="links.imprint || imprint" target="_blank" rel="noopener">Impressum</a>
  <a v-if="links.privacy || privacy" :href="links.privacy || privacy" target="_blank" rel="noopener">Datenschutz</a>
</template>
