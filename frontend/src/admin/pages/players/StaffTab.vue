<script setup lang="ts">
import { computed, ref } from 'vue'
import OrgIcon from '@/components/OrgIcon.vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import { ORG_KEYS, ORG_NAMES } from '@/lib/orgs'
import type { Building, Member } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MoreButton from '../../components/MoreButton.vue'
import SortHead from '../../components/SortHead.vue'
import { fits, openRow, usePart } from '../../lists'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'
import StaffWindow from './StaffWindow.vue'

/** Alle Wachen mit Personal als kurze Liste. Jede öffnet sich in einem eigenen Fenster. */
const props = defineProps<{ detail: PlayerDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const game = useGame()
const editable = computed(() => admin.can('PLAYERS_EDIT'))
const trainings = computed(() => admin.choices?.trainings ?? [])
const trainingName = computed(() => new Map(trainings.value.map((t) => [t.key, t.name])))
const running = computed(() => props.detail.buildings.reduce((sum, b) => sum + b.courses.length, 0))
const members = computed(() => {
  const map = new Map<number, Member[]>()
  for (const m of props.detail.personnel) {
    const list = map.get(m.buildingId)
    if (list) list.push(m)
    else map.set(m.buildingId, [m])
  }
  return map
})

interface Row { building: Building; type: string; org?: string; space: number; learning: number }
const rows = computed<Row[]>(() => props.detail.buildings.filter((b) => b.personnelCapacity > 0).map((building) => {
  const type = admin.buildingType.get(building.typeId)
  return { building, type: type?.name ?? '', org: type?.org, space: Math.max(0, building.personnelCapacity - building.personnel), learning: (members.value.get(building.id) ?? []).filter((m) => m.course).length }
}))
const orgs = computed(() => ORG_KEYS.filter((key) => rows.value.some((r) => r.org === key)))

const search = ref('')
const org = ref('')
/** Trifft die Suche nur Leute oder ihre Ausbildungen, beginnt das Fenster gleich mit ihnen. */
const station = (r: Row) => fits(search.value, r.building.name, r.type, r.building.place)
const matches = (r: Row) => station(r) || (members.value.get(r.building.id) ?? []).some((m) => fits(search.value, m.name, ...m.trainings.map((t) => trainingName.value.get(t))))
const sort = ref<'name' | 'people' | 'space' | 'learning'>('name')
const ascending = ref(true)
function sortBy(by: typeof sort.value) {
  ascending.value = sort.value === by ? !ascending.value : by === 'name'
  sort.value = by
}
const value = (r: Row) => (sort.value === 'people' ? r.building.personnel : sort.value === 'space' ? r.space : r.learning)
const found = computed(() => rows.value.filter((r) => (!org.value || r.org === org.value) && (!search.value.trim() || matches(r)))
  .sort((a, b) => (sort.value === 'name' ? 0 : value(a) - value(b)) * (ascending.value ? 1 : -1)
    || a.building.name.localeCompare(b.building.name, 'de', { numeric: true }) * (sort.value === 'name' && !ascending.value ? -1 : 1)))
const { part, rest, step, more } = usePart(() => found.value, 50, () => [search.value, org.value])

const openId = ref<number>()
/** Die Reihenfolge beim Öffnen. So springt beim Blättern nichts, wenn sich die Zahlen ändern. */
const order = ref<number[]>([])
const openIndex = computed(() => order.value.indexOf(openId.value ?? -1))
const opened = computed(() => rows.value.find((r) => r.building.id === openId.value))
const firstSearch = ref('')
function show(row: Row) {
  order.value = found.value.map((r) => r.building.id)
  firstSearch.value = search.value.trim() && !station(row) ? search.value : ''
  openId.value = row.building.id
}
function turn(by: number) {
  firstSearch.value = ''
  openId.value = order.value[openIndex.value + by]
}

const training = ref('')
const busy = ref(false)
async function teachAll() {
  busy.value = true
  const result = await admin.attempt(() => adminApi.teach(props.detail.account.id, [training.value]))
  busy.value = false
  if (!result) return
  game.toast(`Neu ausgebildet: ${result.count}`, 'success')
  emit('changed')
}
async function finish() {
  if (await admin.run('Lehrgänge beendet', () => adminApi.finishCourses(props.detail.account.id))) emit('changed')
}
</script>

<template>
  <EmptyNote v-if="!rows.length" icon="people" title="Keine Wachen mit Personal" />
  <div v-else class="staff">
    <div class="actions">
      <input v-model="search" class="input find" type="search" placeholder="Wache, Name oder Ausbildung" aria-label="Personal suchen" />
      <select v-if="orgs.length > 1" v-model="org" class="input org" aria-label="Organisation">
        <option value="">Alle Organisationen</option>
        <option v-for="key in orgs" :key="key" :value="key">{{ ORG_NAMES[key] }}</option>
      </select>
      <span class="muted">{{ formatNumber(found.length) }} {{ found.length === 1 ? 'Wache' : 'Wachen' }}, {{ formatNumber(detail.personnel.length) }} Leute</span>
    </div>
    <div v-if="found.length" class="scroll">
      <table class="table">
        <thead>
          <tr>
            <SortHead by="name" label="Wache" :sort="sort" :ascending="ascending" @sort="sortBy" />
            <SortHead by="people" label="Personal" num :sort="sort" :ascending="ascending" @sort="sortBy" />
            <SortHead by="space" label="Frei" num :sort="sort" :ascending="ascending" @sort="sortBy" />
            <SortHead by="learning" label="Im Lehrgang" num :sort="sort" :ascending="ascending" @sort="sortBy" />
            <th />
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in part" :key="row.building.id" class="go" @click="openRow($event, () => show(row))">
            <td><span class="name"><OrgIcon v-if="row.org" :org="(row.org as never)" /> <span><strong>{{ row.building.name }}</strong><small class="muted">{{ [row.type, row.building.place].filter(Boolean).join(', ') }}</small></span></span></td>
            <td class="num">{{ row.building.personnel }} von {{ row.building.personnelCapacity }}</td>
            <td class="num">{{ row.space }}</td>
            <td class="num">{{ row.learning || '–' }}</td>
            <td class="num"><button type="button" class="btn btn-small" :aria-label="`${row.building.name} öffnen`" @click="show(row)">{{ editable ? 'Hinzufügen und ausbilden' : 'Ansehen' }}</button></td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">Keine Wache passt zur Suche.</p>
    <MoreButton :rest="rest" :step="step" @more="more" />
    <section v-if="editable" class="box">
      <h2>Für alle Wachen auf einmal</h2>
      <div class="actions">
        <select v-model="training" class="input org" aria-label="Ausbildung">
          <option value="" disabled>Ausbildung wählen</option>
          <option v-for="t in trainings" :key="t.key" :value="t.key">{{ t.name }}</option>
        </select>
        <ConfirmButton title="An alle vergeben" text="Ausbildung an das gesamte passende Personal aller Wachen vergeben?" :disabled="busy || !training" @confirm="teachAll">An alle Wachen vergeben</ConfirmButton>
        <ConfirmButton title="Lehrgänge beenden" :text="`Laufende Lehrgänge (${running}) sofort beenden?`" :disabled="!running" @confirm="finish">Lehrgänge sofort beenden ({{ running }})</ConfirmButton>
      </div>
    </section>
    <StaffWindow
      v-if="opened" :key="opened.building.id" :user-id="detail.account.id" :building="opened.building" :members="members.get(opened.building.id) ?? []" :editable="editable" :first-search="firstSearch"
      :previous="openIndex > 0" :next="openIndex >= 0 && openIndex < order.length - 1" @turn="turn" @close="openId = undefined" @changed="emit('changed')"
    />
  </div>
</template>

<style scoped>
.staff { display: grid; gap: 14px; }
.find { width: 300px; max-width: 100%; }
.org { width: auto; max-width: 100%; }
.name { display: flex; align-items: center; gap: 10px; }
small { display: block; }
</style>
