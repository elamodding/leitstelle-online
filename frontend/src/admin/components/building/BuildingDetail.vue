<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { centersOf, nearestCenter, standInOf } from '@/lib/dispatchers'
import type { Building } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { Position } from '../../types'
import AdminMap from '../AdminMap.vue'
import ConfirmButton from '../ConfirmButton.vue'

const props = defineProps<{ building: Building; buildings: Building[]; editable: boolean }>()
const emit = defineEmits<{ changed: []; deleted: [] }>()
const admin = useAdmin()
const name = ref('')
const level = ref(0)
const extensions = ref<string[]>([])
const moving = ref(false)
const point = ref<Position>()
const busy = ref(false)
const offers = computed(() => admin.buildingType.get(props.building.typeId)?.extensions ?? [])
const extensionNames = computed(() =>
  props.building.extensions.map((key) => offers.value.find((e) => e.key === key)?.name ?? key).join(', '))

// Nur bei Änderungen an diesen Feldern zurücksetzen, sonst gingen Eingaben beim Nachladen verloren.
watch(() => JSON.stringify([props.building.name, props.building.level, props.building.extensions]), () => {
  name.value = props.building.name
  level.value = props.building.level
  extensions.value = [...props.building.extensions]
}, { immediate: true })

async function change(success: string, action: () => Promise<unknown>): Promise<boolean> {
  busy.value = true
  const done = await admin.run(success, action)
  busy.value = false
  return done
}

async function save() {
  const body = { name: name.value.trim(), level: level.value, extensions: extensions.value }
  if (await change('Gebäude gespeichert', () => adminApi.saveBuilding(props.building.id, body))) emit('changed')
}

function startMove() {
  point.value = undefined
  moving.value = true
}

async function move() {
  const position = point.value
  if (!position) return
  if (await change('Gebäude verschoben', () => adminApi.moveBuilding(props.building.id, position))) {
    moving.value = false
    emit('changed')
  }
}

const centers = computed(() => (props.building.slots && !props.building.allianceId ? centersOf(props.buildings, props.building.userId) : []))
const standIn = computed(() => standInOf(props.building, centers.value, Date.now()))
const center = computed(() => centers.value.find((c) => c.id === props.building.centerId))
async function assign(event: Event) {
  const select = event.target as HTMLSelectElement
  const id = Number(select.value) || undefined
  if (await change('Leitstelle zugeordnet', () => adminApi.assignCenter(props.building.id, id))) emit('changed')
  else select.value = String(center.value?.id ?? 0)
}

async function remove() {
  if (await change('Gebäude gelöscht', () => adminApi.deleteBuilding(props.building.id))) emit('deleted')
}
</script>

<template>
  <form v-if="editable" class="detail" @submit.prevent="save">
    <div class="fields">
      <label class="field">Name <input v-model="name" class="input" maxlength="60" required /></label>
      <label class="field">Ausbaustufe <input v-model.number="level" class="input" type="number" min="0" max="20" required /></label>
    </div>
    <fieldset v-if="offers.length">
      <legend>Erweiterungen</legend>
      <label v-for="e in offers" :key="e.key" class="check"><input v-model="extensions" type="checkbox" :value="e.key" /> {{ e.name }}</label>
    </fieldset>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !name.trim()">Speichern</button>
      <button type="button" class="btn" :disabled="busy" @click="startMove">Verschieben</button>
    </div>
  </form>
  <label v-if="editable && centers.length" class="field">Zuständige Leitstelle
    <select class="input" :value="center?.id ?? 0" :disabled="busy" @change="assign">
      <option :value="0">Automatisch die nächste ({{ nearestCenter(building, centers)!.name }})</option>
      <option v-for="c in centers" :key="c.id" :value="c.id">{{ c.name }}</option>
    </select>
  </label>
  <!-- Außerhalb des Formulars: Die Rückfrage hat ihr eigenes, dessen Absenden sonst auch speichern würde. -->
  <div v-if="editable" class="actions">
    <ConfirmButton title="Gebäude löschen" :text="`„${building.name}“ mit Fahrzeugen und Personal löschen?`" :disabled="busy" @confirm="remove">Gebäude löschen</ConfirmButton>
  </div>
  <dl v-if="!editable" class="facts">
    <dt>Ausbaustufe</dt><dd>{{ building.level }}</dd>
    <dt>Erweiterungen</dt><dd>{{ extensionNames || 'keine' }}</dd>
    <template v-if="centers.length"><dt>Leitstelle</dt><dd>{{ center?.name ?? `${nearestCenter(building, centers)!.name} (automatisch)` }}<template v-if="standIn">, bis zur ersten fertigen Ausbildung vertreten durch {{ standIn.name }}</template></dd></template>
  </dl>
  <BaseDialog v-if="moving" title="Gebäude verschieben" @close="moving = false">
    <form class="form" @submit.prevent="move">
      <AdminMap v-model="point" :start="{ lat: building.lat, lon: building.lon }" :marks="buildings" />
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !point">Hierher verschieben</button>
        <button type="button" class="btn" @click="moving = false">Abbrechen</button>
      </div>
    </form>
  </BaseDialog>
</template>

<style scoped>
.detail { display: grid; gap: 10px; }
fieldset { display: flex; flex-wrap: wrap; gap: 6px 16px; margin: 0; border: 1px solid var(--line); border-radius: var(--radius); }
</style>
