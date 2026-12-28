<script lang="ts">
import { computed, ref } from 'vue'
import { request } from '@/lib/api'

/** Einmal je Besuch geladen, egal an wie vielen Stellen die Links stehen. */
const links = ref<{ imprint?: string; privacy?: string }>({})
let loading: Promise<void> | undefined
const load = () => (loading ??= request<typeof links.value>('GET', '/api/v1/site/legal').then((found) => { links.value = found }, () => { loading = undefined }))
</script>

<script setup lang="ts">
/** Impressum und Datenschutzerklärung. Zeigt nur, was der Owner veröffentlicht hat. `outside` heißt: Wir sind nicht auf der Seite des Spiels, dort hilft nur eine ganze Adresse. `imprint` und `privacy` springen ein, solange das Spiel selbst keine Seite hat. */
const props = defineProps<{ imprint?: string; privacy?: string; outside?: boolean }>()
const usable = (url?: string) => (url && (!props.outside || url.startsWith('http')) ? url : undefined)
const shown = computed(() => ({ imprint: usable(links.value.imprint) || props.imprint, privacy: usable(links.value.privacy) || props.privacy }))
void load()
</script>

<template>
  <a v-if="shown.imprint" :href="shown.imprint" target="_blank" rel="noopener">Impressum</a>
  <a v-if="shown.privacy" :href="shown.privacy" target="_blank" rel="noopener">Datenschutz</a>
</template>
