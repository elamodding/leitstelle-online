<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber, formatRelative } from '@/lib/format'
import { missingLines, progressOf } from '@/lib/mission'
import type { TravelTime, Vehicle } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import FmsBadge from './FmsBadge.vue'
import OrgIcon from './OrgIcon.vue'

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const selected = ref(new Set<number>())
const travelTimes = ref(new Map<number, TravelTime>())
const loadingTimes = ref(true)
const busy = ref(false)

const mission = computed(() => game.missions.get(props.id))
const assigned = computed(() => [...game.vehicles.values()].filter((v) => v.missionId === props.id))
const onSite = computed(() => assigned.value.filter((v) => v.status === 4))
const enroute = computed(() =>
  assigned.value.filter((v) => v.status === 3).sort((a, b) => (a.arriveAt ?? '').localeCompare(b.arriveAt ?? '')),
)
const free = computed(() =>
  [...game.vehicles.values()]
    .filter((v) => (v.status === 1 || v.status === 2) && !v.missionId)
    .sort((a, b) => seconds(a) - seconds(b) || a.id - b.id),
)
const missing = computed(() => missingLines(mission.value?.requirements ?? []))
const progress = computed(() => (mission.value ? progressOf(mission.value, game.now) : 0))
/** Wechselt, sobald ein Fahrzeug frei wird, losfährt oder ankommt. Dann stimmen die Fahrzeiten nicht mehr. */
const freeKey = computed(() => free.value.map((v) => `${v.id}:${v.version}`).sort().join())

function seconds(vehicle: Vehicle) {
  return travelTimes.value.get(vehicle.id)?.seconds ?? Number.MAX_SAFE_INTEGER
}

let request = 0
watch(freeKey, async () => {
  const freeIds = new Set(free.value.map((v) => v.id))
  selected.value = new Set([...selected.value].filter((id) => freeIds.has(id)))
  const current = ++request
  loadingTimes.value = true
  const times = freeIds.size ? await game.attempt(() => api.travelTimes(props.id)) : []
  if (current !== request) return
  if (times) travelTimes.value = new Map(times.map((t) => [t.vehicleId, t]))
  loadingTimes.value = false
}, { immediate: true })

function toggle(id: number) {
  if (!selected.value.delete(id)) selected.value.add(id)
}

async function alarm() {
  if (!selected.value.size || busy.value) return
  busy.value = true
  const result = await game.attempt(() => api.alarm(props.id, [...selected.value]))
  busy.value = false
  if (!result) return
  selected.value = new Set()
  if (result.rejected.length) {
    game.toast(`${result.rejected.length} Fahrzeug(e) waren nicht mehr verfügbar.`, 'error')
  }
}

async function recall(vehicles: Vehicle[]) {
  busy.value = true
  await game.attempt(() => api.recall(props.id, vehicles.map((v) => v.id)))
  busy.value = false
}

function stationName(vehicle: Vehicle) {
  return game.buildings.get(vehicle.buildingId)?.name
}

/** Enter alarmiert, außer der Fokus liegt auf einem anderen Bedienelement. */
function onEnter(event: KeyboardEvent) {
  if ((event.target as HTMLElement).closest('button')) return
  event.preventDefault()
  void alarm()
}
</script>

<template>
  <BaseDialog v-if="mission" wide :title="mission.keyword" @close="emit('close')" @keydown.enter="onEnter">
    <template #title>
      <OrgIcon :org="mission.org" :size="26" />
      <div class="head">
        <h2><s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s> {{ mission.keyword }}</h2>
        <p class="muted">{{ mission.address }} | {{ formatRelative(mission.createdAt, game.now) }}</p>
      </div>
      <div class="status">
        <div class="bar"><div :style="{ width: `${progress * 100}%` }" /></div>
        <p>
          <template v-if="mission.workEndsAt">
            Noch {{ formatDuration((new Date(mission.workEndsAt).getTime() - game.now) / 1000) }}
          </template>
          <template v-else-if="progress > 0">Abarbeitung unterbrochen</template>
          <span class="staff org-fire">Feuerwehr <b>{{ mission.personnelOnSite.fire ?? 0 }}</b></span>
        </p>
      </div>
    </template>

    <div class="banner" :class="{ ok: !missing.length }" role="status">
      <template v-if="missing.length"><p v-for="line in missing" :key="line">{{ line }}</p></template>
      <p v-else>Alle Anforderungen sind vor Ort erfüllt.</p>
    </div>

    <div class="columns">
      <div>
        <h3>Fahrzeuge an der Einsatzstelle</h3>
        <table v-if="onSite.length" class="table">
          <tbody>
            <tr v-for="vehicle in onSite" :key="vehicle.id">
              <td><FmsBadge :status="4" /></td>
              <td>{{ vehicle.callsign }} <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</span></td>
              <td>{{ stationName(vehicle) }}</td>
              <td class="num">{{ vehicle.crew }} Kräfte</td>
              <td class="num"><button class="btn btn-small" :disabled="busy" @click="recall([vehicle])">Rückalarmieren</button></td>
            </tr>
          </tbody>
        </table>
        <p v-else class="empty">Noch kein Fahrzeug vor Ort.</p>

        <h3>Fahrzeuge auf Anfahrt</h3>
        <table v-if="enroute.length" class="table">
          <tbody>
            <tr v-for="vehicle in enroute" :key="vehicle.id">
              <td><FmsBadge :status="3" /></td>
              <td>{{ vehicle.callsign }} <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</span></td>
              <td class="num">{{ formatDuration((new Date(vehicle.arriveAt ?? 0).getTime() - game.now) / 1000) }}</td>
              <td class="num"><button class="btn btn-small" :disabled="busy" @click="recall([vehicle])">Rückalarmieren</button></td>
            </tr>
          </tbody>
        </table>
        <p v-else class="empty">Kein Fahrzeug auf Anfahrt.</p>
        <p v-if="assigned.length > 1" class="all">
          <button class="btn" :disabled="busy" @click="recall(assigned)">Alle eigenen Fahrzeuge rückalarmieren</button>
        </p>
      </div>

      <div>
        <section class="info" :class="`org-${mission.org}`">
          <p>{{ mission.description }}</p>
          <ul>
            <li v-for="(r, i) in mission.requirements" :key="i">
              {{ formatNumber(r.required) }} {{ r.label }}
              <span>({{ formatNumber(r.present) }} vor Ort, {{ formatNumber(mission.withEnroute[i]?.present ?? 0) }} mit Anfahrt)</span>
            </li>
          </ul>
          <p class="reward">{{ formatNumber(mission.credits) }} Credits</p>
        </section>

        <h3>Freie Fahrzeuge</h3>
        <table v-if="free.length" class="table free">
          <thead><tr><th /><th>Status</th><th>Fahrzeug</th><th class="num">Fahrzeit</th><th>Wache</th></tr></thead>
          <tbody>
            <tr v-for="vehicle in free" :key="vehicle.id" :class="{ chosen: selected.has(vehicle.id) }" @click="toggle(vehicle.id)">
              <td><input type="checkbox" :checked="selected.has(vehicle.id)" :aria-label="`${vehicle.callsign} auswählen`" @click.stop="toggle(vehicle.id)" /></td>
              <td><FmsBadge :status="vehicle.status" /></td>
              <td>{{ vehicle.callsign }} <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</span></td>
              <td class="num">
                <template v-if="travelTimes.has(vehicle.id)">{{ formatDuration(seconds(vehicle)) }}</template>
                <template v-else>{{ loadingTimes ? '…' : 'keine Straßenverbindung' }}</template>
              </td>
              <td>{{ stationName(vehicle) }}</td>
            </tr>
          </tbody>
        </table>
        <p v-else class="empty">Kein Fahrzeug frei.</p>
      </div>
    </div>

    <template #footer>
      <button class="btn btn-primary" :disabled="!selected.size || busy" @click="alarm">
        Alarmieren ({{ selected.size }})
      </button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.head { min-width: 0; }
.head h2 { font-size: 20px; text-transform: uppercase; }
.status { flex: 1; max-width: 460px; margin-left: auto; text-align: right; display: grid; gap: 6px; }
.bar { height: 16px; background: #000; border-radius: 3px; overflow: hidden; }
.bar div { height: 100%; background: var(--mission-working); transition: width 0.5s linear; }
.staff { margin-left: 10px; padding: 2px 7px; border-radius: 3px; background: var(--org); color: #fff; }
.banner { padding: 8px 12px; background: #8c1a20; color: #fff; font-weight: 600; }
.banner.ok { background: #23662f; }
.columns { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; padding: 12px; }
.columns > div { min-width: 0; }
h3 { margin: 12px 0 6px; font-size: 15px; }
.columns > div > h3:first-child { margin-top: 0; }
.all { margin-top: 10px; }
.info { padding: 10px 12px; border-radius: 4px; background: color-mix(in srgb, var(--org) 45%, #000); color: #fff; }
.info ul { margin: 8px 0; padding-left: 18px; }
.info li span { opacity: 0.8; }
.reward { font-weight: 600; }
.free tbody tr { cursor: pointer; }
.free tbody tr:hover { background: var(--surface-2); }
.free .chosen, .free .chosen:hover { background: #1f3d27; }
@media (max-width: 900px) { .columns { grid-template-columns: 1fr; } .status { display: none; } }
</style>
