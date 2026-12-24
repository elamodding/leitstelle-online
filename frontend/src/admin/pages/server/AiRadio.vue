<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { RadioLines, TextList } from '../../types'

defineProps<{ active: boolean }>()

const admin = useAdmin()
const state = ref<RadioLines>()
const texts = ref<TextList[]>([])
const busy = ref(false)
/** Nach Anlass gruppiert, in der Reihenfolge der festen Texte. */
const groups = computed(() => texts.value
  .map((t) => ({ key: t.key, label: t.label.replace(/^Funk: /, '').replace(/, auch mit .*/, ''), lines: state.value?.lines.filter((l) => l.key === t.key) ?? [] }))
  .filter((g) => g.lines.length))

async function act(action: () => Promise<RadioLines>) {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (next) state.value = next
  return next
}
onMounted(async () => {
  texts.value = (await admin.attempt(adminApi.texts)) ?? []
  await act(adminApi.radioLines)
})
async function write() {
  const next = await act(adminApi.writeRadioLines)
  if (next?.last && !next.last.error) admin.notify(`${next.last.added} neue Funksprüche`)
}
</script>

<template>
  <section v-if="state" class="box">
    <h2>Neue Funksprüche</h2>
    <p>
      Die KI schreibt ab und zu neue Funksprüche, solange gespielt wird. Sie mischen sich unter deine festen Texte, noch nicht gehörte
      kommen zuerst. Ohne KI bleibt es bei den vorhandenen.
    </p>
    <p v-if="state.last" role="status">Letzter Versuch {{ formatStamp(state.last.at) }}: {{ state.last.error ?? `${state.last.added} neue Funksprüche` }}</p>
    <div class="actions">
      <button class="btn" :disabled="busy || !active" @click="write">{{ busy ? 'Schreibt …' : 'Jetzt neue schreiben' }}</button>
      <button type="button" class="link" @click="admin.go('system')">Häufigkeit und Anteil einstellen</button>
    </div>
    <p v-if="!active" class="muted">Richte dafür oben die KI ein.</p>
    <details v-for="group in groups" :key="group.key">
      <summary>{{ group.label }} ({{ group.lines.length }})</summary>
      <ul class="lines">
        <li v-for="line in group.lines" :key="line.id">
          <span>{{ line.text }} <small class="muted">{{ formatStamp(line.createdAt) }}</small></span>
          <button class="btn btn-small" :disabled="busy" :aria-label="`„${line.text}“ löschen`" @click="act(() => adminApi.deleteRadioLine(line.id))">Löschen</button>
        </li>
      </ul>
    </details>
    <p class="muted">An den Anbieter gehen nur Textbausteine, keine Daten von Spielern.</p>
  </section>
</template>

<style scoped>
.lines { display: grid; gap: 6px; margin: 6px 0; padding: 0; list-style: none; }
.lines li { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
</style>
