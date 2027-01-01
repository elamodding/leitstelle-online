<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { carrierProblem, isAway, isHome, missingFor, toFollow, type Follow, type FollowOffer } from '@/lib/courses'
import { formatNumber } from '@/lib/format'
import { trainingName, usefulAt } from '@/lib/staff'
import type { Member, Training, Vehicle } from '@/lib/types'
import { useFollow } from '@/follow'
import FollowChoice from './FollowChoice.vue'

/** Wählt Teilnehmer für einen Lehrgang und die Fahrzeuge, die sie zur Schule bringen. `price` gilt je Person. */
const props = defineProps<{ training: Training; members: Member[]; loaded: boolean; seats: number; price: number; busy: boolean; verb: string; follows: FollowOffer[] }>()
const emit = defineEmits<{ submit: [ids: number[], vehicleIds: number[], follow: Follow] }>()
const game = useGame()
const text = ref('')
const selected = ref(new Set<number>())
/** Fahrzeuge, die die Teilnehmer ihrer Wache zur Schule bringen. */
const picked = ref(new Set<number>())
const followUp = ref<string>()
const follow = useTemplateRef('follow')
const { able } = useFollow()
function reset() {
  selected.value = new Set()
  picked.value = new Set()
  follow.value?.reset()
}
watch(() => props.training.key, reset)
defineExpose({ reset })

const stationOf = (m: Member) => game.buildings.get(m.buildingId)
const vehicleOf = (m: Member) => game.vehicles.get(m.vehicleId ?? 0)
/** Wer diesen Lehrgang brauchen kann, auch wenn dafür noch etwas fehlt. */
const useful = computed(() => props.members.filter((m) => {
  const vehicle = vehicleOf(m)
  return !isAway(m) && !m.trainings.includes(props.training.key)
    && usefulAt(props.training, game.buildingType.get(stationOf(m)?.typeId ?? 0), [...game.vehicleTypes, ...game.equipmentTypes], game.trainings)
    && (!vehicle || isHome(vehicle))
}))
const available = computed(() => useful.value.filter((m) => !missingFor(props.training, m).length))
const waiting = computed(() => useful.value.length - available.value.length)
const requirements = computed(() => props.training.requires.map((key) => trainingName(key, game.trainings)).join(', '))
const chosen = computed(() => available.value.filter((m) => selected.value.has(m.id)))
/** Je Wache eine Gruppe, freie Kräfte zuerst. */
const groups = computed(() => {
  const needle = text.value.trim().toLowerCase()
  const result = new Map<number, Member[]>()
  for (const m of [...available.value].sort((a, b) => Number(!!a.vehicleId) - Number(!!b.vehicleId) || a.id - b.id)) {
    const station = stationOf(m)
    // Wer schon gewählt ist, bleibt sichtbar, samt den Fahrzeugen seiner Wache.
    if (station && (selected.value.has(m.id) || `${m.name} ${station.name}`.toLowerCase().includes(needle))) {
      result.set(station.id, [...(result.get(station.id) ?? []), m])
    }
  }
  return [...result].map(([id, list]) => {
    const people = list.filter((m) => selected.value.has(m.id))
    const parked = [...game.vehicles.values()].filter((v) => v.buildingId === id && isHome(v) && !v.outOfService && !v.restock?.until)
      .sort((a, b) => a.callsign.localeCompare(b.callsign, 'de', { numeric: true }))
    const carriers = people.length ? parked.filter((v) => picked.value.has(v.id)) : []
    return {
      id, list, people, carriers, name: game.buildings.get(id)?.name ?? '',
      free: parked.filter((v) => !carriers.includes(v)), problem: people.length ? carrierProblem(people, carriers, game.vehicleType) : '',
    }
  }).sort((a, b) => a.name.localeCompare(b.name, 'de', { numeric: true }))
})
const carriers = computed(() => groups.value.flatMap((g) => g.carriers))
const ready = computed(() => chosen.value.length > 0 && groups.value.every((g) => !g.problem))
const vehicleLabel = (v: Vehicle) => {
  const type = game.vehicleType.get(v.typeId)
  return `${v.callsign} (${type?.shortName}, ${type?.maxCrew} Plätze)`
}
function pick(event: Event) {
  const select = event.target as HTMLSelectElement
  picked.value.add(Number(select.value))
  select.value = ''
}
/** Einen Folgelehrgang, den niemand der Gewählten besuchen kann, nimmt der Server nicht an. */
const next = computed(() => props.follows.find((o) => o.training.key === followUp.value))
const pointless = computed(() => {
  if (!next.value) return false
  const count = able(props.training, next.value.training, chosen.value).length
  return !count || count > (next.value.seats ?? count)
})
const total = computed(() => props.price * chosen.value.length)

function toggle(member: Member) {
  if (!selected.value.delete(member.id)) selected.value.add(member.id)
}
</script>

<template>
  <p v-if="requirements" class="text"><strong>Vorher nötig:</strong> {{ requirements }}</p>
  <label class="find">Teilnehmer suchen <input v-model="text" class="input" type="search" placeholder="Name oder Wache" /></label>
  <div class="people">
    <fieldset v-for="{ id, name, list, people, carriers: going, free, problem } in groups" :key="id">
      <legend>{{ name }}</legend>
      <div v-if="people.length" class="ride">
        <button v-for="v in going" :key="v.id" type="button" class="btn btn-small" :aria-label="`${v.callsign} nicht mitnehmen`" @click="picked.delete(v.id)">{{ vehicleLabel(v) }} ✕</button>
        <select v-if="free.length && (problem || !going.length)" class="input" :aria-label="`${name}: Fahrzeug zur Schule`" @change="pick">
          <option value="">{{ going.length ? 'Weiteres Fahrzeug wählen' : 'Fahrzeug zur Schule wählen' }}</option>
          <option v-for="v in free" :key="v.id" :value="v.id">{{ vehicleLabel(v) }}</option>
        </select>
        <span v-if="problem" class="note">{{ free.length || going.length ? problem : 'Hier steht gerade kein Fahrzeug, das fahren kann.' }}</span>
      </div>
      <label v-for="member in list" :key="member.id" class="person">
        <input type="checkbox" :checked="selected.has(member.id)" :disabled="!selected.has(member.id) && chosen.length >= seats" @change="toggle(member)" />
        {{ member.name }} <span class="muted">{{ vehicleOf(member)?.callsign ?? 'frei' }}</span>
      </label>
    </fieldset>
    <p v-if="!groups.length" class="empty">{{ loaded ? 'Niemand kann gerade an diesem Lehrgang teilnehmen.' : 'Personal wird geladen …' }}</p>
  </div>
  <p v-if="waiting" class="text note">{{ waiting }} {{ waiting === 1 ? 'weiterer Person fehlt' : 'weiteren Personen fehlt' }} dafür noch: {{ requirements }}.</p>
  <FollowChoice v-if="available.length" ref="follow" v-model="followUp" :training="training" :offers="follows" :pool="available" :chosen="chosen" />
  <slot />
  <div class="send">
    <button class="btn btn-primary" :disabled="busy || !ready || chosen.length > seats || pointless || game.funds < total" @click="emit('submit', chosen.map((m) => m.id), carriers.map((v) => v.id), toFollow(next))">
      {{ chosen.length }} {{ chosen.length === 1 ? 'Person' : 'Personen' }} {{ verb }} ({{ formatNumber(total) }} Credits)
    </button>
  </div>
</template>

<style scoped>
.find { display: grid; gap: 4px; padding: 0 10px 10px; }
.send { padding: 0 10px 10px; }
.text { margin: 0; padding: 0 10px 10px; }
.note { color: var(--fms-3); }
.people { max-height: 34vh; overflow: auto; margin: 0 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
fieldset { margin: 0; padding: 0 8px 8px; border: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 2px 10px; }
legend { padding: 8px 0 4px; font-weight: 600; color: #fff; }
.ride { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: center; gap: 6px 8px; padding-bottom: 4px; }
.ride .input { width: auto; max-width: 100%; }
.person { display: flex; align-items: center; gap: 6px; }
.person .muted { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
