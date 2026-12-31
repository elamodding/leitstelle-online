<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { isAway, isHome } from '@/lib/courses'
import { formatDuration } from '@/lib/format'
import { useSorting } from '@/lib/sorting'
import { trainingName } from '@/lib/staff'
import type { Building, Member } from '@/lib/types'
import CampaignSection from './CampaignSection.vue'
import SortHeader from './SortHeader.vue'
import StaffGrant from './StaffGrant.vue'
import StaffMove from './StaffMove.vue'

/** Personal einer Wache: werben, verlegen, entlassen, Ausbildungen und Einteilung sehen. */
const props = defineProps<{ building: Building; members: Member[]; loaded: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const confirming = ref(false)
const moving = ref(false)
const selected = ref(new Set<number>())

const minimum = computed(() =>
  (game.buildingType.get(props.building.typeId)?.capacity.staff ?? []).reduce((sum, s) => sum + s.count, 0),
)
const vehicleOf = (m: Member) => game.vehicles.get(m.vehicleId ?? 0)
const trainingsOf = (m: Member) => m.trainings.map((t) => trainingName(t, game.trainings)).join(', ')
const away = (m: Member) => {
  const vehicle = vehicleOf(m)
  return isAway(m) || (!!vehicle && !isHome(vehicle))
}
const { sorted, sortBy, ariaSort } = useSorting(
  computed(() => props.members),
  { name: (m) => m.name, rank: (m) => m.missions, age: (m) => m.age ?? 0, trainings: trainingsOf, vehicle: (m) => vehicleOf(m)?.callsign ?? '' },
  'name',
)
/** Dienstgrad und Alter, falls das Spiel eine Laufbahn kennt. */
const careers = computed(() => props.members.some((m) => m.rank))
const movable = computed(() => game.has('staffMoves') && !props.building.allianceId && !viewedPlayer)
const chosen = computed(() => props.members.filter((m) => selected.value.has(m.id) && !away(m)))

/** Auf dem Weg hierher, am Steuer eines Fahrzeugs, das Personal wegbringt, oder nach einem Lehrgang unterwegs. */
function tripOf(member: Member) {
  const vehicle = game.vehicles.get(member.tripVehicleId ?? 0)
  if (vehicle?.movingTo) return vehicle.movingTo === props.building.id ? `Wechselt hierher, unterwegs mit ${vehicle.callsign}` : `Bringt Personal nach ${game.buildings.get(vehicle.movingTo)?.name ?? 'woanders'}`
  return vehicle?.courseId ? 'Wartet an der Schule auf die Rückfahrt' : 'Auf dem Heimweg'
}

function toggle(member: Member) {
  if (!selected.value.delete(member.id)) selected.value.add(member.id)
}

async function run(action: () => Promise<void>) {
  busy.value = true
  await game.attempt(action)
  busy.value = false
  emit('changed')
}
async function dismiss() {
  if (!confirming.value) {
    confirming.value = true
    return
  }
  confirming.value = false
  await run(() => api.dismiss(props.building.id, chosen.value.map((m) => m.id)))
  selected.value = new Set()
}
function moved() {
  moving.value = false
  selected.value = new Set()
  emit('changed')
}
</script>

<template>
  <h3>Personal <span class="muted">{{ building.personnel }} von {{ building.personnelCapacity }} Plätzen belegt</span></h3>
  <CampaignSection v-if="!building.allianceId" :building="building" />
  <StaffGrant v-if="game.me?.social && !building.allianceId && !viewedPlayer" :building="building" :selected="[...selected]" @changed="emit('changed')" />
  <div class="bar">
    <button v-if="movable" type="button" class="btn" :disabled="busy" :aria-expanded="moving" @click="moving = !moving">Personal verlegen ({{ chosen.length }})</button>
    <button type="button" class="btn dismiss" :disabled="busy || !chosen.length" @click="dismiss" @blur="confirming = false">{{ confirming ? `${chosen.length} wirklich entlassen?` : `Ausgewählte entlassen (${chosen.length})` }}</button>
  </div>
  <StaffMove v-if="movable && moving" :building="building" :members="members" :chosen="chosen" @moved="moved" @close="moving = false" />
  <p v-if="minimum" class="text muted">{{ movable ? 'Verlegen und entlassen' : 'Entlassen' }} geht nur, solange danach mindestens {{ minimum }} Personen mit den Pflichtausbildungen der Wache hier bleiben.</p>
  <p v-if="careers" class="text muted">Mit jedem Einsatz sammelt dein Personal Erfahrung und steigt im Dienstgrad auf. Wer in den Ruhestand geht, arbeitet vorher seine Nachfolge ein: Ausbildungen und Platz im Fahrzeug bleiben.</p>
  <table class="table" data-guide="staff-list">
    <thead>
      <tr>
        <th scope="col"><span class="sr">Auswahl</span></th>
        <SortHeader :sort="ariaSort('name')" @sort="sortBy('name')">Name</SortHeader>
        <SortHeader v-if="careers" :sort="ariaSort('rank')" @sort="sortBy('rank')">Dienstgrad</SortHeader>
        <SortHeader v-if="careers" :sort="ariaSort('age')" @sort="sortBy('age')">Alter</SortHeader>
        <SortHeader :sort="ariaSort('trainings')" @sort="sortBy('trainings')">Ausbildungen</SortHeader>
        <SortHeader :sort="ariaSort('vehicle')" @sort="sortBy('vehicle')">Einteilung</SortHeader>
      </tr>
    </thead>
    <tbody>
      <tr v-for="member in sorted" :key="member.id">
        <td>
          <input type="checkbox" :checked="selected.has(member.id) && !away(member)" :disabled="away(member)" :aria-label="`${member.name} auswählen`" @change="toggle(member)" />
        </td>
        <td>{{ member.name }}</td>
        <td v-if="careers">{{ member.rank ?? '–' }} <small class="muted count">{{ member.missions }} {{ member.missions === 1 ? 'Einsatz' : 'Einsätze' }}</small></td>
        <td v-if="careers">{{ member.age }}</td>
        <td>
          {{ trainingsOf(member) || '–' }}
          <small v-if="member.course && member.courseEndsAt" class="course">
            Im Lehrgang {{ trainingName(member.course, game.trainings) }}, noch {{ formatDuration((new Date(member.courseEndsAt).getTime() - game.now) / 1000) }}<template v-if="member.followUp">, danach {{ trainingName(member.followUp, game.trainings) }}</template>
          </small>
          <small v-else-if="member.tripVehicleId" class="course">{{ tripOf(member) }}</small>
        </td>
        <td>{{ vehicleOf(member)?.callsign ?? (building.volunteer ? 'bei Alarm' : 'frei') }}</td>
      </tr>
    </tbody>
  </table>
  <p v-if="!members.length" class="empty">{{ loaded ? 'Noch kein Personal.' : 'Personal wird geladen …' }}</p>
</template>

<style scoped>
.bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 0 10px 8px; }
.dismiss { margin-left: auto; }
.text { padding: 0 10px 8px; }
.count { display: block; }
.course { display: block; color: var(--fms-3); }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
</style>
