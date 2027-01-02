<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { isAway, isHome } from '@/lib/courses'
import { dutyText, offDutyText } from '@/lib/duty'
import { droneChoice, fittedType } from '@/lib/drone'
import { lockedBy } from '@/lib/equipment'
import { formatDateTime, formatDuration, formatNumber } from '@/lib/format'
import { pictureOf as packPicture } from '@/lib/graphics'
import { refittable } from '@/lib/refit'
import { breathingNeed, canPickUpDoctor, countTrainings, crewProblem, notReadyReason, requiredText, trainingName, understaffed } from '@/lib/staff'
import type { DutyHours, DutyScope, Member, Vehicle, VehicleMission } from '@/lib/types'
import { prealertText } from '@/lib/prealert'
import { usePrealert } from '@/lib/usePrealert'
import { useStaff } from '@/staff'
import { hornChoice } from '@/lib/siren'
import NoteBox from './NoteBox.vue'
import BaseDialog from './BaseDialog.vue'
import DroneSwitch from './DroneSwitch.vue'
import DutyFields from './DutyFields.vue'
import EquipmentSection from './EquipmentSection.vue'
import FmsBadge from './FmsBadge.vue'
import PackPicture from './PackPicture.vue'
import RefitSection from './RefitSection.vue'
import { restockText, serviceText } from '@/lib/restock'
import LowLoaderSection from './LowLoaderSection.vue'
import ResaleSection from './ResaleSection.vue'
import TradeSection from './TradeSection.vue'
import { useMarket } from '@/lists'

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const { members, loaded, reload } = useStaff()
const market = useMarket()
const busy = ref(false)
const history = ref<VehicleMission[]>()
const target = ref<number>()
/** Noch nicht gespeicherte Einteilung. */
const draft = ref<Set<number>>()

const vehicle = computed(() => game.vehicles.get(props.id))
const callsign = ref(vehicle.value?.callsign ?? '')
const type = computed(() => game.vehicleType.get(vehicle.value?.typeId ?? 0))
/** Mit Drohne braucht es Drohnensteuerer und hat weniger Plätze. */
const fitted = computed(() => type.value && vehicle.value && fittedType(type.value, vehicle.value))
const station = computed(() => game.buildings.get(vehicle.value?.buildingId ?? 0))
const picture = computed(() => vehicle.value && packPicture(game.looks.vehicle(vehicle.value.userId, vehicle.value.buildingId, type.value?.key)))
const home = computed(() => isHome(vehicle.value))
const reason = computed(() => (vehicle.value ? notReadyReason(vehicle.value, fitted.value, game.trainings, station.value?.volunteer ? game.limits.minBreathing : 0) : ''))
/** Folgelehrgänge der Leute, die mit diesem Fahrzeug an der Schule sind. */
const followUp = computed(() => [...new Set(members.value.flatMap((m) => (m.tripVehicleId === props.id && m.followUp ? [trainingName(m.followUp, game.trainings)] : [])))].join(', '))

/** Ehrenamtliche haben keine feste Besatzung, solange das Fahrzeug auf der Wache steht. */
const volunteers = computed(() => !!station.value?.volunteer)
const breathing = computed(() => (type.value ? breathingNeed(fitted.value ?? type.value, game.limits.minBreathing) : 0))

const assigned = computed(() => members.value.filter((m) => m.vehicleId === props.id))
const crew = computed(() => draft.value ?? new Set(assigned.value.map((m) => m.id)))
/** Eigene Besatzung und freie Kräfte der Wache. */
const pool = computed(() => members.value
  .filter((m) => m.vehicleId === props.id || (m.buildingId === vehicle.value?.buildingId && !m.vehicleId && !isAway(m)))
  .sort((a, b) => Number(b.vehicleId === props.id) - Number(a.vehicleId === props.id)
    || b.trainings.length - a.trainings.length || a.id - b.id))
const shown = computed(() => (home.value ? pool.value : assigned.value))
const problem = computed(() => {
  if (!type.value) return ''
  const ready = pool.value.filter((m) => crew.value.has(m.id) && !isAway(m))
  return crewProblem(ready.length, countTrainings(ready), fitted.value ?? type.value, game.trainings, vehicle.value?.doctorPickup)
})
/** Einsatzbereit, aber mit weniger Leuten als vorgesehen. */
const thin = computed(() => (type.value ? understaffed(pool.value.filter((m) => crew.value.has(m.id) && !isAway(m)).length, fitted.value ?? type.value) : ''))
const targets = computed(() => [...game.buildings.values()].filter((b) =>
  b.id !== vehicle.value?.buildingId && type.value?.allowedBuildings.includes(game.buildingType.get(b.typeId)?.key ?? '')
  && !lockedBy(type.value.key, b, game.buildingType.get(b.typeId)).length))

onMounted(async () => {
  history.value = await game.attempt(() => api.vehicleMissions(props.id)) ?? []
})

function toggle(member: Member) {
  const next = new Set(crew.value)
  if (!next.delete(member.id)) next.add(member.id)
  draft.value = next
}

async function cancel(mission: number) {
  busy.value = true
  await game.attempt(() => api.recall(mission, [props.id]))
  busy.value = false
}

const area = computed(() => game.stagingAreas.get(vehicle.value?.stagingId ?? 0))
const fetching = computed(() => [...game.containers.values()].find((c) => c.fetchedBy === props.id))
async function sendHome() {
  busy.value = true
  await game.attempt(() => api.recallFromStaging(area.value!.id, [props.id]))
  busy.value = false
}

async function run(action: () => Promise<Vehicle>, crewChanged = false) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) {
    game.apply({ type: 'vehicle.status', at: '', data: result })
    await reload()
    if (crewChanged) draft.value = undefined
  }
  busy.value = false
  return result
}
/** Inzwischen anderweitig vergebene Kräfte fallen weg, sonst scheitert das Speichern ohne sichtbaren Grund. */
const save = () => run(() => api.setCrew(props.id, pool.value.filter((m) => crew.value.has(m.id)).map((m) => m.id)), true)
const fill = () => run(() => api.autoCrew(props.id), true)
const duty = ref<DutyHours | undefined>(vehicle.value?.duty)
const scope = ref<DutyScope>('VEHICLE')
const dutyChanged = computed(() => scope.value !== 'VEHICLE' || JSON.stringify(duty.value) !== JSON.stringify(vehicle.value?.duty))
async function saveDuty() {
  busy.value = true
  const changed = await game.attempt(() => api.setDuty(props.id, duty.value, scope.value))
  changed?.forEach((data) => game.apply({ type: 'vehicle.status', at: '', data }))
  if (changed) {
    game.toast(changed.length > 1 ? `Dienstzeit für ${changed.length} Fahrzeuge gespeichert` : 'Dienstzeit gespeichert')
    scope.value = 'VEHICLE'
  }
  busy.value = false
}
const fitAirHorn = () => run(() => api.fitAirHorn(props.id))
const military = computed(() => type.value?.org === 'bundeswehr' && type.value.capabilities.callsign !== 'sar')
/** Springt sie gerade ein, bleibt sie für danach trotzdem als Reserve eingetragen. */
const { prealerting, ready: prealertable, prealert, cancelPrealert } = usePrealert()
const prealerted = computed(() => (vehicle.value ? prealertText(vehicle.value, game.now) : ''))
const reserve = computed(() => !!vehicle.value?.reserve || !!vehicle.value?.standsInFor)
const toggleReserve = () => run(() => api.reserve(props.id, !reserve.value))
const service = () => run(() => api.serviceVehicle(props.id))
const toggleStandby = () => run(() => api.standby(props.id, !vehicle.value?.standby))
/** Eigene Fahrzeuge zum Koppeln, nach Wachen geordnet, die eigene Wache zuerst. */
const partners = computed(() => {
  const own = [...game.vehicles.values()].filter((v) => v.id !== props.id && v.userId === vehicle.value?.userId)
  const groups = new Map<number, Vehicle[]>()
  own.forEach((v) => groups.set(v.buildingId, [...(groups.get(v.buildingId) ?? []), v]))
  return [...groups].map(([id, list]) => ({ id, name: game.buildings.get(id)?.name ?? 'Wache', list: list.sort((a, b) => a.callsign.localeCompare(b.callsign, 'de', { numeric: true })) }))
    .sort((a, b) => Number(b.id === vehicle.value?.buildingId) - Number(a.id === vehicle.value?.buildingId) || a.name.localeCompare(b.name, 'de'))
})
const pair = (event: Event) => run(() => api.pair(props.id, Number((event.target as HTMLSelectElement).value) || undefined))
const toggleDoctor = () => run(() => api.setDoctorPickup(props.id, !vehicle.value?.doctorPickup), true)
const toggleService = () => run(() => api.setOutOfService(props.id, !vehicle.value?.outOfService))
async function rename() {
  const name = callsign.value.trim()
  if (name && name !== vehicle.value?.callsign) await run(() => api.renameVehicle(props.id, name))
}
async function relocate() {
  const id = target.value
  if (id !== undefined && await run(() => api.relocate(props.id, id))) target.value = undefined
}
const STATES: Record<VehicleMission['state'], string> = { OPEN: 'läuft', DONE: 'abgeschlossen', EXPIRED: 'abgelaufen' }
</script>

<template>
  <BaseDialog v-if="vehicle && type" :title="vehicle.callsign" @close="emit('close')">
    <div v-if="picture" class="picture"><PackPicture :picture="picture" :height="240" :lit="vehicle.status === 3" :flying="!!type.capabilities.air && !!vehicle.departAt && new Date(vehicle.departAt).getTime() <= game.now" /></div>
    <p class="text lead">
      <FmsBadge :status="game.statusOf(vehicle)" /> <strong>{{ type.shortName }}</strong> <span class="muted">{{ type.name }}</span>
      · {{ station?.name }}
      <span v-if="reason || vehicle.offDuty" class="note">{{ reason || offDutyText(vehicle) }}</span>
      <span v-if="vehicle.restock && !vehicle.restock.until && !vehicle.schoolTrip" class="note">{{ restockText(vehicle) }}</span>
      <span v-if="followUp" class="muted follow-up">Nach dem Lehrgang geht es dort weiter mit: {{ followUp }}</span>
      <span v-if="vehicle.doctorDue" class="note">{{ vehicle.status === 7 ? 'trifft unterwegs den Notarzt' : 'holt am Krankenhaus einen Notarzt ab' }}, noch {{ formatDuration(Math.max(0, (new Date(vehicle.doctorDue).getTime() - game.now) / 1000)) }}</span>
      <span v-else-if="vehicle.doctorAboard" class="note">Notarzt vom Krankenhaus an Bord</span>
    </p>
    <div v-if="area" class="bar area">
      <span>{{ vehicle.status === 2 ? 'Steht einsatzbereit bei' : vehicle.missionId ? 'Fährt nach dem Einsatz zu' : 'Fährt zu' }} <button class="link" @click="game.dialog = { kind: 'staging', id: area.id }">{{ area.name }}</button>.</span>
      <button class="btn" :disabled="busy" @click="sendHome">{{ vehicle.missionId ? 'Danach zur Wache' : 'Zurück zur Wache' }}</button>
    </div>
    <p v-if="fetching" class="bar">Holt {{ game.equipmentType.get(fetching.typeId)?.shortName }} in {{ fetching.address }} ab.</p>
    <NoteBox kind="VEHICLE" :id="vehicle.id" class="text" />
    <form class="bar" @submit.prevent="rename">
      <label>Funkrufname <input v-model="callsign" class="input" maxlength="60" required /></label>
      <button class="btn" :disabled="busy || !callsign.trim() || callsign.trim() === vehicle.callsign">Umbenennen</button>
    </form>
    <template v-if="game.limits.prealertMinutes && !viewedPlayer">
      <h3>Voralarm <span class="muted">{{ prealerted || 'nicht voralarmiert' }}</span></h3>
      <div class="bar">
        <button v-if="prealerted" class="btn" :disabled="prealerting" @click="cancelPrealert([vehicle])">Voralarm aufheben</button>
        <button v-else class="btn" :disabled="prealerting || !prealertable([vehicle]).length" @click="prealert([vehicle])">Voralarmieren</button>
      </div>
      <p class="text muted">Die Besatzung macht sich schon fertig und fährt beim Alarm sofort los. Nach {{ game.limits.prealertMinutes }} Minuten endet der Voralarm von selbst. Das geht im Status 2 auf der Wache. Disponenten lassen voralarmierte Fahrzeuge für dich stehen.</p>
    </template>
    <div class="bar">
      <button class="btn" :disabled="busy || !home" @click="toggleService">
        {{ vehicle.outOfService ? 'Wieder in Dienst nehmen' : 'Außer Dienst nehmen (Status 6)' }}
      </button>
      <button class="btn" @click="game.locate(vehicle); game.dialog = null">Auf der Karte zeigen</button>
    </div>
    <form @submit.prevent="saveDuty">
      <h3>Dienstzeit <span class="muted">{{ vehicle.duty ? dutyText(vehicle.duty) : 'rund um die Uhr' }}</span></h3>
      <DutyFields v-model="duty" class="fields" />
      <div class="bar">
        <label>Gilt für
          <select v-model="scope" class="input">
            <option value="VEHICLE">nur dieses Fahrzeug</option>
            <option value="STATION">alle {{ type.shortName }} dieser Wache</option>
            <option value="ALL">alle deine {{ type.shortName }}</option>
          </select>
        </label>
        <button class="btn" :disabled="busy || !dutyChanged || duty?.days.length === 0">Dienstzeit speichern</button>
      </div>
      <p class="text muted">Außerhalb der Dienstzeit ist das Fahrzeug nicht alarmierbar (Status 6). Laufende und vorgemerkte Einsätze erledigt es noch.</p>
    </form>
    <template v-if="vehicle.nextMissionIds.length">
      <h3>Folgeeinsätze <span class="muted">{{ vehicle.nextMissionIds.length }} von {{ game.limits.followUps }} Plätzen</span></h3>
      <ol class="next">
        <li v-for="mission in vehicle.nextMissionIds" :key="mission">
          <div>
            <span>{{ game.missions.get(mission)?.keyword ?? 'Einsatz' }} <span class="muted">{{ game.missions.get(mission)?.address }}</span></span>
            <button class="btn btn-small" :disabled="busy" @click="cancel(mission)">Abbestellen</button>
          </div>
        </li>
      </ol>
    </template>
    <form v-if="targets.length" class="bar" @submit.prevent="relocate">
      <label>Umstationieren nach
        <select v-model="target" class="input" required>
          <option v-for="b in targets" :key="b.id" :value="b.id">{{ b.name }}</option>
        </select>
      </label>
      <button class="btn" :disabled="busy || !!draft || vehicle.status !== 2 || !home || target === undefined">Verlegen</button>
      <span class="muted">{{ draft ? 'Speichere zuerst die Besatzung.' : volunteers ? 'Die Ehrenamtlichen bleiben bei ihrer Wache.' : 'Die Besatzung zieht mit um.' }}</span>
    </form>

    <template v-if="station && (vehicle.equipment.length || (home && station.equipment.length))">
      <h3>Ausrüstung</h3>
      <EquipmentSection :building="station" :type="game.buildingType.get(station.typeId)" :vehicle="vehicle" />
    </template>

    <RefitSection v-if="refittable(type) && (game.has('refits') || vehicle.refitUntil) && !viewedPlayer" :vehicle="vehicle" />

    <template v-if="hornChoice(type)">
      <h3>Horn <span class="muted">{{ vehicle.airHorn ? 'Presslufthorn' : 'E-Horn' }}</span></h3>
      <div v-if="!vehicle.airHorn" class="bar">
        <button class="btn" :disabled="busy || game.funds < game.limits.airHornCost" @click="fitAirHorn">Presslufthorn einbauen für {{ formatNumber(game.limits.airHornCost) }} Credits</button>
      </div>
    </template>

    <template v-if="droneChoice(type)">
      <h3>Drohne</h3>
      <div class="text drone">
        <DroneSwitch :vehicle="vehicle" @changed="draft = undefined; reload()" />
        <span class="muted">{{ vehicle.drone === false ? 'Zählt als normales MTF, die Drohne bleibt auf der Wache.' : 'Zählt als Drohneneinheit. Die Drohnensteuerer fahren zuerst mit, wer keinen Platz hat, bleibt auf der Wache.' }}</span>
      </div>
    </template>

    <template v-if="game.has('maintenance') && !type.capabilities.air && !viewedPlayer">
      <h3>Wartung <span class="muted">{{ formatNumber(Math.round((vehicle.odometer ?? 0) / 1000)) }} km gefahren</span></h3>
      <div class="bar">
        <span>{{ serviceText(vehicle, game.limits.serviceKm) }}</span>
        <button class="btn" :disabled="busy || !home || !!vehicle.restock?.until || !!vehicle.refitUntil || !vehicle.sinceService" @click="service">Zur Wartung schicken</button>
      </div>
      <p class="text muted">Die Wartung kostet nur Zeit. Ist sie überfällig, bleibt das Fahrzeug unterwegs leichter liegen.</p>
    </template>

    <template v-if="!viewedPlayer">
      <h3>Reserve</h3>
      <label class="text doctor">
        <input type="checkbox" :checked="reserve" :disabled="busy" @change="toggleReserve" /> Als Reserve zurückhalten
        <span class="muted">Es bleibt auf der Wache, bis du es selbst für einen Einsatz auswählst. Disponenten, Vorlagen und gekoppelte Fahrzeuge nehmen es nicht mit.<template v-if="game.has('maintenance')"> Ist ein Fahrzeug desselben Typs in der Werkstatt oder liegen geblieben, springt es von selbst ein.</template></span>
      </label>
      <p v-if="vehicle.standsInFor" class="text note">Springt gerade für {{ game.vehicles.get(vehicle.standsInFor)?.callsign ?? 'ein anderes Fahrzeug' }} ein und rückt so lange ganz normal aus.</p>
    </template>

    <template v-if="military">
      <h3>Bereitschaft</h3>
      <label class="text doctor">
        <input type="checkbox" :checked="vehicle.standby" :disabled="busy" @change="toggleStandby" /> Sofortbereitschaft
        <span class="muted">Rückt deutlich schneller aus als der Rest der Kaserne. Das geht für {{ game.limits.standbyVehicles }} Fahrzeuge, in großen Kasernen für die Hälfte.</span>
      </label>
    </template>

    <template v-if="partners.length">
      <h3>Fest gekoppelt</h3>
      <label class="text pair">
        <select class="input" :value="vehicle.partnerId ?? ''" :disabled="busy" aria-label="Fest gekoppeltes Fahrzeug" @change="pair">
          <option value="">Mit keinem Fahrzeug</option>
          <optgroup v-for="group in partners" :key="group.id" :label="group.name">
            <option v-for="v in group.list" :key="v.id" :value="v.id">{{ v.callsign }}{{ v.partnerId && v.partnerId !== vehicle.id ? ' (schon gekoppelt)' : '' }}</option>
          </optgroup>
        </select>
        <span class="muted">Wählst du eins von beiden für einen Einsatz aus, ist das andere gleich mit ausgewählt, wenn es frei ist. Disponenten schicken auch beide.</span>
      </label>
    </template>

    <template v-if="canPickUpDoctor(type)">
      <h3>Notarzt</h3>
      <label v-if="canPickUpDoctor(type)" class="text doctor">
        <input type="checkbox" :checked="vehicle.doctorPickup" :disabled="busy || !home" @change="toggleDoctor" />
        Notarzt bei Alarm im nächsten Krankenhaus abholen
        <span class="muted">Dann genügt ein Notfallsanitäter, ein Platz bleibt frei. Kostet {{ formatNumber(game.limits.doctorCost) }} Credits je Abholung. Mit eigenem Notarzt an Bord fährt es direkt.</span>
      </label>
    </template>

    <template v-if="volunteers && home">
      <h3>Besatzung <span class="muted">bis zu {{ vehicle.crew }} von {{ fitted?.maxCrew ?? type.maxCrew }} Plätzen</span></h3>
      <p class="text">
        Auf einer ehrenamtlichen Wache entscheidet sich bei jedem Alarm neu, wer kommt und mitfährt.
        <template v-if="breathing">Zum Ausrücken braucht das Fahrzeug mindestens {{ breathing }} AGT<template v-if="fitted?.requiredTrainings.length"> und {{ requiredText(fitted, game.trainings) }}</template>.</template>
        Finden sich nicht genug Leute, meldet es sich über Funk ab und ist {{ game.limits.pauseMinutes }} Minuten nicht einsatzbereit.
      </p>
    </template>
    <template v-else>
    <h3>Besatzung <span class="muted">{{ crew.size }} von {{ type.maxCrew }} Plätzen, vorgesehen mindestens {{ type.minCrew }}<template v-if="fitted?.requiredTrainings.length">, nötig {{ requiredText(fitted, game.trainings) }}</template></span></h3>
    <p v-if="!home" class="text muted">{{ vehicle.stagingId && vehicle.status === 2 ? 'Im Bereitstellungsraum' : 'Unterwegs' }} lässt sich die Besatzung nicht ändern.</p>
    <p v-else-if="loaded && (problem || thin)" class="text note" role="status">{{ problem || `${thin}. Das Fahrzeug rückt trotzdem aus.` }}</p>
    <ul>
      <li v-for="member in shown" :key="member.id">
        <label>
          <input type="checkbox" :checked="crew.has(member.id)" :disabled="busy || !home || (!crew.has(member.id) && crew.size >= type.maxCrew)" @change="toggle(member)" />
          {{ member.name }}
          <span class="muted">{{ member.trainings.map((t) => trainingName(t, game.trainings)).join(', ') }}</span>
          <span v-if="isAway(member)" class="note">im Lehrgang</span>
        </label>
      </li>
    </ul>
    <p v-if="!shown.length" class="empty">{{ loaded ? 'Auf dieser Wache ist niemand frei. Stelle Personal in den Wachendetails ein.' : 'Personal wird geladen …' }}</p>
    <div v-if="!volunteers" class="bar">
      <button class="btn btn-primary" :disabled="busy || !draft || !home" @click="save">Besatzung speichern</button>
      <button class="btn" :disabled="busy || !home" @click="fill">Automatisch auffüllen</button>
    </div>
    </template>

    <LowLoaderSection v-if="!viewedPlayer && !market.loanOf(vehicle.id)" :vehicle="vehicle" :home="home" @loaded="emit('close')" />

    <h3>Letzte Einsätze</h3>
    <table v-if="history?.length" class="table">
      <thead><tr><th>Alarmiert</th><th>Einsatz</th><th>Adresse</th><th>Stand</th></tr></thead>
      <tbody>
        <tr v-for="entry in history" :key="entry.missionId">
          <td>{{ formatDateTime(entry.alarmedAt) }}</td>
          <td><button v-if="entry.state !== 'OPEN' && !viewedPlayer && vehicle.userId === game.me?.id" class="link" title="Einsatzbericht öffnen" @click="game.dialog = { kind: 'records', id: entry.missionId }">{{ entry.keyword }}</button><template v-else>{{ entry.keyword }}</template></td>
          <td>{{ entry.address }}</td>
          <td>{{ STATES[entry.state] }}</td>
        </tr>
      </tbody>
    </table>
    <p v-else class="empty">{{ history ? 'Noch keine Einsätze.' : 'Einsätze werden geladen …' }}</p>

    <TradeSection v-if="market.available && (market.loanOf(vehicle.id) || game.alliance && game.has('vehicleTrade'))" :vehicle="vehicle" />
    <ResaleSection v-if="!viewedPlayer && !market.loanOf(vehicle.id)" :vehicle="vehicle" :home="home" @sold="emit('close')" />
  </BaseDialog>
</template>

<style scoped>
.follow-up { display: block; }
.pair { display: grid; gap: 6px; justify-items: start; }
.picture { display: grid; place-items: center; padding: 14px; background: linear-gradient(var(--surface-3) 0 78%, var(--track) 78%); }
.picture > * { width: 340px; }
h3 { padding: 14px 10px 8px; font-size: 15px; }
.link { padding: 0; background: none; border: 0; color: inherit; font: inherit; text-align: left; text-decoration: underline; text-underline-offset: 3px; cursor: pointer; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.text { padding: 0 10px 8px; }
.lead { padding-top: 12px; }
.fields { padding: 0 10px 6px; }
.note { color: var(--fms-3); }
.bar { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 8px; padding: 6px 10px; }
.bar label { display: grid; gap: 4px; min-width: 240px; }
ul { margin: 0; padding: 0 10px 6px; max-height: 34vh; overflow: auto; list-style: none; }
.next { margin: 0; padding: 0 10px 6px 28px; list-style: decimal; }
.next li { padding: 3px 0; }
.next div { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
li label { display: flex; gap: 6px; padding: 2px 0; }
.area { align-items: center; }
.drone { display: grid; gap: 6px; }
.doctor { display: block; }
.doctor .muted { display: block; margin: 4px 0 0 24px; }
</style>
