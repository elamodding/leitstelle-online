<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { ServerLog } from '../../types'

const props = defineProps<{ running: boolean }>()
const SOURCES: { key: ServerLog; label: string }[] = [
  { key: 'APP', label: 'Spiel' }, { key: 'ROUTING', label: 'Routing' }, { key: 'TASK', label: 'Letzte Aufgabe' },
  { key: 'INSTALL', label: 'Installer' }, { key: 'IMPORT', label: 'Import der Straßendaten' }, { key: 'NGINX', label: 'Webserver (Fehler)' },
]
const PAUSE_MS = 4_000
const admin = useAdmin()
const source = ref<ServerLog>(props.running ? 'TASK' : 'APP')
const live = ref(true)
const text = ref<string>()
const failed = ref(false)
const view = ref<HTMLElement>()
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

async function load() {
  clearTimeout(timer)
  const wanted = source.value
  try {
    const answer = await adminApi.serverLog(wanted)
    if (wanted !== source.value || closed) return
    failed.value = false
    // Wer nach oben geblättert hat, liest gerade.
    const atEnd = !view.value || view.value.scrollHeight - view.value.scrollTop - view.value.clientHeight < 40
    text.value = answer.text
    if (atEnd) void nextTick(() => view.value?.scrollTo({ top: view.value.scrollHeight }))
  } catch {
    failed.value = true
  }
  clearTimeout(timer)
  if (live.value && !closed) timer = setTimeout(load, PAUSE_MS)
}
onMounted(load)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})
watch(source, () => {
  text.value = undefined
  void load()
})
watch(live, (on) => (on ? void load() : clearTimeout(timer)))

function save() {
  const url = URL.createObjectURL(new Blob([text.value ?? ''], { type: 'text/plain' }))
  Object.assign(document.createElement('a'), { href: url, download: `leitstelle-${source.value.toLowerCase()}.log` }).click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
  admin.notify('Protokoll gespeichert')
}
</script>

<template>
  <section class="box">
    <h2>Protokolle</h2>
    <div class="actions">
      <label class="field">Quelle <select v-model="source" class="input"><option v-for="s in SOURCES" :key="s.key" :value="s.key">{{ s.label }}</option></select></label>
      <label class="check"><input v-model="live" type="checkbox" /> Laufend aktualisieren</label>
      <button v-if="!live" type="button" class="btn btn-small" @click="load">Aktualisieren</button>
      <button type="button" class="btn btn-small" :disabled="!text" @click="save">Als Datei speichern</button>
    </div>
    <p v-if="failed" class="muted" role="status">Das Protokoll ist gerade nicht abrufbar.</p>
    <pre ref="view" tabindex="0" aria-label="Protokoll">{{ text === undefined ? 'Wird geladen …' : text.trim() || 'Keine Einträge.' }}</pre>
    <p class="muted">Protokolle können IP-Adressen und Namen enthalten. Gib sie nicht ungeprüft weiter.</p>
  </section>
</template>

<style scoped>
pre { margin: 0; padding: 10px; max-height: 60vh; min-height: 180px; overflow: auto; background: #111; border: 1px solid var(--line); font-size: 12px; line-height: 1.45; }
</style>
