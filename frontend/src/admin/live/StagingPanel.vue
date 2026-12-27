<script setup lang="ts">
import { reactive, ref } from 'vue'
import FmsBadge from '@/components/FmsBadge.vue'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../api'
import ConfirmButton from '../components/ConfirmButton.vue'
import { useAdmin } from '../store'
import type { GlobalArea, LiveMission, Position } from '../types'
import type { Drawing, Shapes } from './shapes'

/** Alle globalen Bereitstellungsräume: einrichten, ansehen, wer dort steht, ändern und auflösen. */
const props = defineProps<{ areas: GlobalArea[]; missions: Map<number, LiveMission>; shapes: Shapes; serverNow: () => number }>()
const drawing = defineModel<Drawing>('drawing')
const emit = defineEmits<{ changed: []; reset: [shape: Drawing]; focus: [position: Position]; mission: [id: number] }>()
const admin = useAdmin()

const name = ref('Bereitstellungsraum')
const busy = ref(false)
const edit = reactive({ id: 0, name: '', keep: false })

async function create() {
  const position = props.shapes.staging
  if (!position) return
  busy.value = true
  const done = await admin.run('Bereitstellungsraum eingerichtet', () => adminApi.createStaging({ name: name.value.trim(), position }))
  busy.value = false
  if (!done) return
  drawing.value = undefined
  emit('reset', 'staging')
  emit('changed')
}
function start({ area }: GlobalArea) {
  Object.assign(edit, { id: area.id, name: area.name, keep: area.keep })
}
async function save() {
  if (!await admin.run('Gespeichert', () => adminApi.editStaging(edit.id, { name: edit.name.trim(), keep: edit.keep }))) return
  edit.id = 0
  emit('changed')
}
async function dissolve(id: number) {
  await admin.run('Bereitstellungsraum wird aufgelöst', () => adminApi.dissolveStaging(id))
  emit('changed')
}
const isOpen = (area: GlobalArea) => new Date(area.area.opensAt).getTime() <= props.serverNow()
const summary = ({ vehicles }: GlobalArea) => {
  const ready = vehicles.filter((v) => v.status === 2).length
  const players = new Set(vehicles.map((v) => v.userId)).size
  return `${vehicles.length} ${vehicles.length === 1 ? 'Fahrzeug' : 'Fahrzeuge'} von ${players} ${players === 1 ? 'Spieler' : 'Spielern'}, ${ready} bereit`
}
</script>

<template>
  <div>
    <form v-if="admin.can('LIVE_CONTROL')" class="form new" @submit.prevent="create">
      <h2>Bereitstellungsraum einrichten</h2>
      <p class="muted">Er ist sofort für alle Spieler offen und bleibt, bis du ihn auflöst. Beim Erstellen einer globalen Lage oder in einer laufenden kannst du ihn auswählen.</p>
      <label class="field">Name <input v-model="name" class="input" maxlength="60" required /></label>
      <div class="actions">
        <button type="button" class="btn btn-small" :aria-pressed="drawing === 'staging'" @click="drawing = 'staging'">{{ shapes.staging ? 'Ort ändern' : 'Ort setzen' }}</button>
        <span class="muted">{{ shapes.staging ? `${shapes.staging.lat.toFixed(4)}, ${shapes.staging.lon.toFixed(4)}` : 'Klicke danach auf die Karte' }}</span>
      </div>
      <div class="actions"><button class="btn btn-primary" :disabled="busy || !shapes.staging || !name.trim()">Einrichten</button></div>
    </form>

    <article v-for="item in areas" :key="item.area.id">
      <header>
        <strong>{{ item.area.name }}</strong>
        <span class="tag" :class="{ 'tag-good': isOpen(item) }">{{ isOpen(item) ? 'offen' : `öffnet ${formatDateTime(item.area.opensAt)}` }}</span>
      </header>
      <p class="muted">{{ item.area.address }}. {{ item.area.keep ? 'Bleibt, bis das Team ihn auflöst.' : 'Schließt mit dem Ende der letzten Lage.' }}</p>
      <p v-for="id in item.area.missionIds" :key="id">Läuft: <button class="link" @click="emit('mission', id)"><u>{{ missions.get(id)?.keyword ?? 'Globale Lage' }}</u></button></p>
      <p v-for="plan in item.planned" :key="plan.id">Geplant: {{ plan.title }}, {{ formatDateTime(plan.startsAt) }}</p>
      <details v-if="item.vehicles.length">
        <summary>{{ summary(item) }}</summary>
        <p v-for="v in item.vehicles" :key="v.id" class="vehicle"><FmsBadge :status="v.status" /> <span>{{ v.callsign }} <span class="muted">{{ admin.vehicleType.get(v.typeId)?.shortName }}, {{ v.owner }}{{ v.keyword ? `, ${v.keyword}` : '' }}</span></span></p>
      </details>
      <p v-else class="muted">Noch keine Fahrzeuge.</p>
      <form v-if="edit.id === item.area.id" class="edit" @submit.prevent="save">
        <label class="field">Name <input v-model="edit.name" class="input" maxlength="60" required /></label>
        <label class="check"><input v-model="edit.keep" type="checkbox" /> Bleibt auch ohne Lage stehen</label>
        <div class="actions"><button class="btn btn-primary" :disabled="!edit.name.trim()">Speichern</button><button type="button" class="btn" @click="edit.id = 0">Abbrechen</button></div>
      </form>
      <div v-else class="actions">
        <button class="btn btn-small" @click="emit('focus', item.area)">Auf der Karte zeigen</button>
        <template v-if="admin.can('LIVE_CONTROL')">
          <button class="btn btn-small" @click="start(item)">Ändern</button>
          <ConfirmButton small title="Auflösen" text="Diesen Bereitstellungsraum auflösen? Alle Fahrzeuge fahren zu ihren Wachen zurück." @confirm="dissolve(item.area.id)">Auflösen</ConfirmButton>
        </template>
      </div>
    </article>
    <p v-if="!areas.length" class="empty">Gerade gibt es keinen globalen Bereitstellungsraum.</p>
  </div>
</template>

<style scoped>
.new { border-bottom: 1px solid var(--line); }
article { display: grid; gap: 6px; padding: 12px 14px; border-bottom: 1px solid var(--line); overflow-wrap: anywhere; }
header { display: flex; justify-content: space-between; gap: 8px; }
p { margin: 0; }
summary { cursor: pointer; }
.vehicle { display: flex; align-items: center; gap: 8px; padding: 4px 0; }
.edit { display: grid; gap: 8px; }
</style>
