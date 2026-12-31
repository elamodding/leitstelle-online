<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import FmsBadge from '@/components/FmsBadge.vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import TemplatePicker from '../components/TemplatePicker.vue'
import { isMajor, missingLines, SPECIAL_LABEL } from '@/lib/mission'
import type { PersonKind } from '@/lib/types'
import { adminApi } from '../api'
import ConfirmButton from '../components/ConfirmButton.vue'
import RequirementsEditor from '../components/RequirementsEditor.vue'
import { useAdmin } from '../store'
import type { GlobalArea, MissionDetail, Requirement } from '../types'
import MissionArea from './MissionArea.vue'
import type { Drawing, Shapes } from './shapes'
import VehicleActions from './VehicleActions.vue'

/** `revision` ändert sich mit jeder Live-Meldung zu diesem Einsatz. */
const props = defineProps<{ id: number; revision: string; areas: GlobalArea[]; shapes: Shapes }>()
const drawing = defineModel<Drawing>('drawing')
const emit = defineEmits<{ close: []; areas: []; reset: [shape: Drawing] }>()
const admin = useAdmin()
const detail = ref<MissionDetail>()
/** Arbeitskopie der Anforderungen, solange sie bearbeitet werden. */
const editing = ref<Requirement[]>()
const template = ref('')
const persons = reactive({ kind: 'PATIENT' as PersonKind, count: 1, department: admin.departments[0] ?? '', child: false, needsDoctor: false, needsTransport: true })
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

async function load() {
  const result = await admin.attempt(() => adminApi.mission(props.id))
  if (closed) return
  // Ein gerade beendeter Einsatz verschwindet gleich auch aus der Lage.
  if (!result) return emit('close')
  detail.value = result
  template.value ||= result.escalatesTo ?? ''
}
onMounted(load)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})
// Fahrzeuge melden sich oft gleichzeitig, eine Abfrage für alle reicht.
watch(() => props.revision, () => {
  clearTimeout(timer)
  timer = setTimeout(load, 300)
})

const mission = computed(() => detail.value?.mission)
const templates = computed(() => admin.choices?.templates.filter((t) => t.major === (!!mission.value && isMajor(mission.value))) ?? [])

const act = async (success: string, action: () => Promise<unknown>) => {
  const done = await admin.run(success, action)
  if (done) await load()
  return done
}
function edit() {
  editing.value = JSON.parse(JSON.stringify(detail.value?.requirements ?? [])) as Requirement[]
}
async function saveRequirements() {
  const next = editing.value
  if (next && await act('Anforderungen geändert', () => adminApi.setRequirements(props.id, next))) editing.value = undefined
}
const escalate = () => act('Einsatz verschärft', () => adminApi.escalate(props.id, template.value))
const addPersons = () => act('Personen hinzugefügt', () => adminApi.addPersons(props.id, {
  ...persons, needsTransport: persons.needsTransport && !mission.value?.global, department: persons.kind === 'PATIENT' ? persons.department : undefined,
}))
async function finish(reward: boolean) {
  if (await admin.run('Einsatz beendet', () => adminApi.finishMission(props.id, reward))) emit('close')
}
async function remove() {
  if (await admin.run('Einsatz gelöscht', () => adminApi.deleteMission(props.id))) emit('close')
}
</script>

<template>
  <div v-if="detail && mission" class="form">
    <div class="actions">
      <h2>{{ mission.keyword }}</h2>
      <span v-if="detail.disguised" class="special" title="Spieler sehen nicht, dass der Einsatz vom Team kommt">{{ SPECIAL_LABEL.HIDDEN }}</span>
      <span v-else-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span>
      <button class="btn btn-small close" @click="emit('close')">Zurück</button>
    </div>
    <p v-if="mission.global"><strong>Globale Großschadenslage</strong>, alle Spieler arbeiten gemeinsam<template v-if="mission.expiresAt">, endet spätestens {{ formatDateTime(mission.expiresAt) }}</template></p>
    <p>{{ mission.description }}</p>
    <dl class="facts">
      <dt>Ort</dt><dd>{{ mission.address }}</dd>
      <dt>{{ mission.major ? 'Gestartet von' : 'Spieler' }}</dt>
      <dd><button v-if="admin.can('PLAYERS_VIEW')" class="link" @click="admin.go('spieler', mission.ownerId)"><u>{{ mission.ownerName }}</u></button><template v-else>{{ mission.ownerName }}</template></dd>
      <dt>Seit</dt><dd>{{ formatDateTime(mission.createdAt) }}</dd>
      <dt>Credits</dt><dd>{{ formatNumber(mission.credits) }}</dd>
      <template v-if="mission.call"><dt>Notruf</dt><dd>{{ mission.call.state === 'RINGING' ? 'wird noch abgefragt' : 'eingestuft, Lage noch nicht bestätigt' }}</dd></template>
      <dt>Personen</dt><dd>{{ mission.persons.length }}</dd>
    </dl>
    <ul v-if="missingLines(mission.requirements).length" class="missing"><li v-for="line in missingLines(mission.requirements)" :key="line">{{ line }}</li></ul>

    <MissionArea v-if="mission.global" v-model:drawing="drawing" :mission-id="id" :keyword="mission.keyword" :areas="areas" :shapes="shapes" @changed="emit('areas')" @reset="emit('reset', $event)" />

    <h3>Fahrzeuge</h3>
    <div v-for="vehicle in detail.vehicles" :key="vehicle.id" class="actions vehicle">
      <FmsBadge :status="vehicle.status" /> <span>{{ vehicle.callsign }}</span>
      <VehicleActions v-bind="vehicle" @done="load" />
    </div>
    <p v-if="!detail.vehicles.length" class="muted">Keine Fahrzeuge zugeordnet.</p>

    <template v-if="admin.can('LIVE_CONTROL')">
      <form v-if="editing" class="stack" @submit.prevent="saveRequirements">
        <RequirementsEditor v-model="editing" />
        <div class="actions"><button class="btn btn-primary">Speichern</button><button type="button" class="btn" @click="editing = undefined">Abbrechen</button></div>
      </form>
      <button v-else class="btn start" @click="edit">Anforderungen ändern</button>

      <form class="actions" @submit.prevent="escalate">
        <TemplatePicker v-model="template" class="grow" :templates="templates" label="Eskalieren zu" />
        <button class="btn end" :disabled="!template">Eskalieren</button>
      </form>

      <form class="stack" @submit.prevent="addPersons">
        <div class="fields">
          <label class="field">Personen <select v-model="persons.kind" class="input"><option value="PATIENT">Patienten</option><option v-if="!mission.global" value="PRISONER">Gefangene</option></select></label>
          <label class="field">Anzahl <input v-model.number="persons.count" class="input" type="number" min="1" max="20" required /></label>
          <template v-if="persons.kind === 'PATIENT'">
            <label class="field">Fachabteilung <select v-model="persons.department" class="input"><option v-for="d in admin.departments" :key="d">{{ d }}</option></select></label>
            <div class="field">
              <label class="check"><input v-model="persons.child" type="checkbox" /> Kinder</label>
              <label class="check"><input v-model="persons.needsDoctor" type="checkbox" /> Notarzt nötig</label>
              <label v-if="!mission.global" class="check"><input v-model="persons.needsTransport" type="checkbox" /> Transport nötig</label>
            </div>
          </template>
        </div>
        <button class="btn start">Personen hinzufügen</button>
      </form>
    </template>
    <div v-if="admin.can('LIVE_FINISH')" class="actions">
      <ConfirmButton title="Mit Belohnung beenden" text="Einsatz sofort beenden und die Credits auszahlen?" @confirm="finish(true)">Mit Belohnung beenden</ConfirmButton>
      <ConfirmButton title="Ohne Belohnung beenden" text="Einsatz sofort beenden, ohne Credits?" @confirm="finish(false)">Ohne Belohnung beenden</ConfirmButton>
      <ConfirmButton title="Einsatz löschen" text="Der Einsatz verschwindet ohne Hinweis beim Spieler. Fahrzeuge fahren zurück." @confirm="remove">Löschen</ConfirmButton>
    </div>
  </div>
</template>

<style scoped>
.close { margin-left: auto; }
.missing { margin: 0; padding: 6px 10px; list-style: none; background: #4a1417; border: 1px solid #8c2329; border-radius: var(--radius); color: #fff; }
.vehicle { padding-bottom: 6px; border-bottom: 1px solid var(--line); }
.stack { display: grid; gap: 8px; }
.start { justify-self: start; }
.grow { flex: 1 1 180px; }
.end { align-self: end; }
</style>
