<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp, fromLocalInput, toLocalInput } from '../../dates'
import { useAdmin } from '../../store'
import type { Release } from '../../types'

const props = defineProps<{ version: string; busy: boolean; available: boolean; plannedAt?: string }>()
const emit = defineEmits<{ start: []; changed: [] }>()
const admin = useAdmin()
const release = ref<Release>()
const checking = ref(false)
/** Ohne die Zeichen, die in Markdown nur der Gestaltung dienen. */
const notes = computed(() => release.value?.notes.trim().replace(/^#+ /gm, '').replace(/\*\*|`/g, ''))

async function check(fresh: boolean) {
  checking.value = true
  release.value = await admin.attempt(() => adminApi.release(fresh)) ?? release.value
  checking.value = false
}
onMounted(() => check(false))

const planned = ref('')
const planning = ref(false)
watch(() => props.plannedAt, (at) => (planned.value = at ? toLocalInput(at) : ''), { immediate: true })
async function plan(at: string | null) {
  planning.value = true
  if (await admin.run(at ? 'Update geplant' : 'Geplantes Update abgesagt', () => adminApi.planUpdate(at))) emit('changed')
  planning.value = false
}
</script>

<template>
  <section class="box">
    <h2>Updates</h2>
    <p>Installiert ist Version {{ version }}.
      <template v-if="release?.newer && release.latest !== version">Neu ist Version {{ release.latest }} vom {{ formatStamp(release.publishedAt) }}.</template>
      <template v-else-if="release">Das ist die neueste Version, geprüft am {{ formatStamp(release.checkedAt) }}.</template>
    </p>
    <p class="muted">Der Server kann fertige Updates nachts von selbst installieren. Uhrzeit und Schalter stehen unter „System“ → „Updates“.</p>
    <div class="actions">
      <ConfirmButton
        v-if="release?.newer && release.latest !== version" title="Update starten" :disabled="busy"
        text="Der Server legt ein Backup an, lädt die neue Version von GitHub und startet das Spiel neu. Ist das unter „System“ → „Updates“ eingeschaltet, werden offene Einsätze danach einmal beendet, außer Großlagen und globalen Lagen. Bezahlt wird die geleistete Arbeit. Es ist dabei einige Minuten nicht erreichbar, mit neuen Straßendaten auch länger. Startet die neue Version nicht, kommt die alte zurück."
        @confirm="emit('start')"
      >
        Version {{ release.latest }} installieren
      </ConfirmButton>
      <button class="btn" :disabled="checking" @click="check(true)">Nach Updates suchen</button>
    </div>
    <h3>Update planen</h3>
    <p v-if="plannedAt">Geplant ist das Update am <strong>{{ formatStamp(plannedAt) }} Uhr</strong>. Bis dahin installiert der Server auch nachts nichts von selbst.</p>
    <p class="muted">Zum Termin installiert der Server die Version, die dann die neueste ist, mit Backup wie beim Knopf oben. Gibt es keine neue, passiert nichts. Die Spieler sehen vorher einen Hinweis mit der Uhrzeit, wie lange vorher steht unter „System“ → „Updates“.</p>
    <form class="actions" @submit.prevent="plan(fromLocalInput(planned) ?? null)">
      <label class="field">Tag und Uhrzeit <input v-model="planned" class="input" type="datetime-local" required :disabled="!available" /></label>
      <button class="btn btn-primary" :disabled="!available || planning || !planned">{{ plannedAt ? 'Termin ändern' : 'Update planen' }}</button>
      <button v-if="plannedAt" type="button" class="btn" :disabled="planning" @click="plan(null)">Absagen</button>
    </form>
    <template v-if="release?.newer && release.notes">
      <h3>Was sich ändert</h3>
      <pre>{{ notes }}</pre>
    </template>
  </section>
</template>

<style scoped>
pre { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; font: inherit; font-size: 13px; }
</style>
