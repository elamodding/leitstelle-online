<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatDuration, formatKm } from '@/lib/format'
import type { StagingGuest, Vehicle } from '@/lib/types'
import { airlineMeters, VEHICLE_TABS } from '@/lib/vehicles'
import BaseDialog from './BaseDialog.vue'
import FmsBadge from './FmsBadge.vue'

/** Ein Bereitstellungsraum: was dort steht, Fahrzeuge hinschicken und zurückholen, umbenennen und auflösen. */
const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
/** Mehr nimmt der Server in einer Anfrage nicht an. */
const MAX_SEND = 100

const area = computed(() => game.stagingAreas.get(props.id))
const own = computed(() => area.value?.userId !== undefined)
const busy = ref(false)
const asking = ref(false)
const text = ref('')
const tab = ref('all')
const picked = ref(new Set<number>())
const name = ref(area.value?.name ?? '')
watch(() => area.value?.name, (value) => (name.value = value ?? ''))

const mine = computed(() => [...game.vehicles.values()].filter((v) => v.stagingId === props.id)
  .sort((a, b) => a.callsign.localeCompare(b.callsign, 'de', { numeric: true })))
/** Im globalen Raum stehen auch die Fahrzeuge der anderen Spieler. */
const guests = ref<StagingGuest[]>([])
const others = computed(() => {
  const groups = new Map<number, { owner: string; vehicles: StagingGuest[] }>()
  for (const guest of guests.value) {
    if (guest.userId === game.me?.id) continue
    const group = groups.get(guest.userId) ?? { owner: guest.owner, vehicles: [] }
    group.vehicles.push(guest)
    groups.set(guest.userId, group)
  }
  return [...groups].map(([id, group]) => ({ id, ...group }))
})
const othersCount = computed(() => others.value.reduce((sum, g) => sum + g.vehicles.length, 0))
const othersReady = computed(() => guests.value.filter((g) => g.userId !== game.me?.id && g.status === 2).length)
let gone = false
onUnmounted(() => (gone = true))
async function loadGuests() {
  if (own.value || !area.value) return
  const result = await api.stagingVehicles(props.id).catch(() => undefined)
  if (result && !gone) guests.value = result
}
// Nach einer Unterbrechung fehlen vielleicht Meldungen.
watch([() => game.stagingMoved, () => game.connected], ([moved, connected], old) => {
  if (!old.length || moved !== old[0] && moved?.id === props.id || connected && !old[1]) void loadGuests()
}, { immediate: true })

const running = computed(() => (area.value?.missionIds ?? []).flatMap((id) => game.missions.get(id) ?? []))
const station = (v: Vehicle) => game.buildings.get(v.buildingId)?.name ?? ''
/** Fahrzeuge anderer Räume dürfen direkt herüberkommen. */
const isFree = (v: Vehicle) => v.stagingId !== props.id && !v.offDuty && !v.missionId && !v.schoolTrip && !v.nextMissionIds.length && (v.status === 1 || v.status === 2)
const away = (v: Vehicle) => (area.value ? airlineMeters(v, area.value) : 0)
const free = computed(() => [...game.vehicles.values()].filter(isFree))
const tabs = computed(() => VEHICLE_TABS.map(({ key, label, matches }) => ({
  key, label, vehicles: free.value.filter((v) => {
    const type = game.typeOf(v)
    return type && matches(type)
  }),
})).filter((t) => t.key === 'all' || t.vehicles.length))
const rows = computed(() => {
  const needle = text.value.trim().toLowerCase()
  const list = (tabs.value.find((t) => t.key === tab.value) ?? tabs.value[0]!).vehicles
  return list.filter((v) => `${v.callsign} ${game.typeOf(v)?.shortName} ${station(v)}`.toLowerCase().includes(needle)).sort((a, b) => away(a) - away(b))
})
/** Was inzwischen woanders gebraucht wird, zählt nicht mehr mit. */
const chosen = computed(() => free.value.filter((v) => picked.value.has(v.id)).map((v) => v.id))
const allPicked = computed(() => rows.value.some((v) => !v.reserve) && rows.value.every((v) => v.reserve || picked.value.has(v.id)))

function toggle(id: number) {
  if (!picked.value.delete(id)) picked.value.add(id)
}
function toggleAll() {
  const add = !allPicked.value
  for (const vehicle of rows.value) {
    // Die Reserve wählt der Spieler einzeln aus.
    if (add && vehicle.reserve) continue
    if (add) picked.value.add(vehicle.id)
    else picked.value.delete(vehicle.id)
  }
}

async function run<T>(action: () => Promise<T>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  return result
}
const emergency = ref(localStorage.getItem('stagingLights') === '1')
watch(emergency, (value) => localStorage.setItem('stagingLights', value ? '1' : '0'))
const count = (n: number) => (n === 1 ? '1 Fahrzeug' : `${n} Fahrzeuge`)
async function send() {
  const result = await run(() => api.sendToStaging(props.id, chosen.value, emergency.value))
  if (!result) return
  picked.value = new Set()
  const { sent, unmanned, rejected } = result
  if (sent.length) game.toast(`${count(sent.length)} unterwegs zum Bereitstellungsraum.`, 'success')
  if (unmanned.length) game.toast(`${count(unmanned.length)} ohne ausreichende Besatzung: Es kamen zu wenige Freiwillige.`)
  if (rejected.length) game.toast(`${count(rejected.length)} nicht geschickt: gerade nicht frei oder ohne Straße dorthin.`)
}
const recall = (ids: number[]) => run(() => api.recallFromStaging(props.id, ids))
async function rename() {
  if (await run(() => api.renameStaging(props.id, name.value.trim()))) game.toast('Umbenannt.', 'success')
}
const dissolve = () => run(() => api.dissolveStaging(props.id))

function where(v: Pick<Vehicle, 'missionId' | 'status' | 'arriveAt'>, keyword?: string): string {
  if (v.missionId || v.status > 2) return keyword ?? game.missions.get(v.missionId ?? 0)?.keyword ?? 'im Einsatz'
  if (v.status === 2) return 'steht bereit'
  const left = v.arriveAt ? (new Date(v.arriveAt).getTime() - game.now) / 1000 : 0
  return `unterwegs hierher${left > 0 ? `, noch ${formatDuration(left)}` : ''}`
}
function show() {
  if (area.value) game.focusOn(area.value.lat, area.value.lon)
  emit('close')
}
</script>

<template>
  <BaseDialog v-if="area" :title="area.name" wide @close="emit('close')">
    <div class="body">
      <div class="head">
        <p>
          {{ area.address }}<template v-if="!own">. Gemeinsamer Bereitstellungsraum für alle Spieler.<template v-if="area.startsAt"> Nächste globale Großschadenslage: {{ formatDateTime(area.startsAt) }}.</template> {{ area.keep ? 'Er bleibt stehen, bis das Team ihn auflöst.' : 'Er schließt mit dem Ende der Lage.' }}</template>
        </p>
        <button v-for="m in running" :key="m.id" class="btn btn-small" @click="game.dialog = { kind: 'mission', id: m.id }">Zur Lage „{{ m.keyword }}“</button>
        <button class="btn btn-small" @click="show">Auf der Karte zeigen</button>
      </div>

      <section>
        <div class="head">
          <h3>Deine Fahrzeuge hier ({{ mine.length }})</h3>
          <button v-if="mine.length > 1" class="btn btn-small" :disabled="busy" @click="recall(mine.map((v) => v.id))">Alle zurück zur Wache</button>
        </div>
        <ul v-if="mine.length">
          <li v-for="v in mine" :key="v.id">
            <FmsBadge :status="game.statusOf(v)" />
            <span class="words"><button class="link" @click="game.dialog = { kind: 'vehicle', id: v.id }">{{ v.callsign }}</button><small class="muted">{{ where(v) }} · {{ station(v) }}</small></span>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${v.callsign} zurück zur Wache`" @click="recall([v.id])">{{ v.missionId ? 'Danach zur Wache' : 'Zur Wache' }}</button>
          </li>
        </ul>
        <p v-else class="muted">Noch keine. Wähle unten Fahrzeuge aus und schicke sie los.</p>
      </section>

      <section v-if="!own">
        <h3>Fahrzeuge der anderen Spieler ({{ othersCount }})</h3>
        <p v-if="othersCount" class="muted">{{ othersReady }} stehen bereit, {{ othersCount - othersReady }} sind unterwegs oder im Einsatz.</p>
        <div v-if="othersCount" class="choice others">
          <details v-for="g in others" :key="g.id" open>
            <summary><strong>{{ g.owner }}</strong> <span class="muted">{{ count(g.vehicles.length) }}</span></summary>
            <ul>
              <li v-for="v in g.vehicles" :key="v.id">
                <FmsBadge :status="v.status" />
                <span class="words">{{ v.callsign }}<small class="muted">{{ game.vehicleType.get(v.typeId)?.shortName }} · {{ where(v, v.keyword) }}</small></span>
              </li>
            </ul>
          </details>
        </div>
        <p v-else class="muted">Bisher hat noch niemand sonst Fahrzeuge geschickt.</p>
      </section>

      <section>
        <h3>Fahrzeuge hierher schicken</h3>
        <p v-if="!own && game.me?.social" class="muted">Social-Media-Accounts nehmen nicht an globalen Einsätzen teil und können hierher keine Fahrzeuge schicken.</p>
        <template v-else>
        <p class="muted">Die Entfernung spielt keine Rolle. Unterwegs und im Raum sind die Fahrzeuge frei und jederzeit alarmierbar.</p>
        <template v-if="free.length">
          <div class="filters" role="group" aria-label="Fahrzeuge nach Art">
            <button v-for="t in tabs" :key="t.key" type="button" class="btn btn-small" :aria-pressed="tab === t.key" @click="tab = t.key">{{ t.label }} {{ t.vehicles.length }}</button>
          </div>
          <div class="head">
            <input v-model="text" class="input search" type="search" placeholder="Fahrzeug oder Wache" aria-label="Fahrzeug oder Wache suchen" />
            <button class="btn btn-small" :disabled="!rows.length" @click="toggleAll">{{ allPicked ? 'Alle abwählen' : 'Alle auswählen' }}</button>
          </div>
          <ul class="choice">
            <li v-for="v in rows" :key="v.id">
              <label>
                <input type="checkbox" :checked="picked.has(v.id)" @change="toggle(v.id)" />
                <span class="words"><strong>{{ v.callsign }}</strong><small class="muted">{{ game.typeOf(v)?.shortName }} · {{ station(v) }}{{ v.reserve ? ' · Reserve' : '' }}{{ v.stagingId ? `, steht in „${game.stagingAreas.get(v.stagingId)?.name ?? ''}“` : '' }}</small></span>
                <span class="muted far">{{ formatKm(away(v)) }}</span>
              </label>
            </li>
            <li v-if="!rows.length" class="muted">Kein passendes Fahrzeug.</li>
          </ul>
        </template>
        <p v-else>Gerade ist kein weiteres Fahrzeug frei.</p>
        </template>
      </section>

      <section v-if="own" class="manage">
        <form class="head" @submit.prevent="rename">
          <label class="field">Name <input v-model="name" class="input" required maxlength="60" /></label>
          <button class="btn" :disabled="busy || !name.trim() || name.trim() === area.name">Umbenennen</button>
        </form>
        <button v-if="!asking" class="btn" @click="asking = true">Raum auflösen</button>
        <div v-else class="head">
          <span>Wirklich auflösen? {{ mine.length ? 'Alle Fahrzeuge fahren zu ihren Wachen zurück, laufende Einsätze enden vorher normal.' : '' }}</span>
          <button class="btn btn-primary" :disabled="busy" @click="dissolve">Ja, auflösen</button>
          <button class="btn" @click="asking = false">Behalten</button>
        </div>
      </section>
    </div>
    <template v-if="free.length && (own || !game.me?.social)" #footer>
      <label class="lights"><input v-model="emergency" type="checkbox" /> Mit Blaulicht fahren</label>
      <span v-if="chosen.length > MAX_SEND" class="muted">Höchstens {{ MAX_SEND }} auf einmal</span>
      <button class="btn btn-primary" :disabled="busy || !chosen.length || chosen.length > MAX_SEND" @click="send">{{ chosen.length ? `${count(chosen.length)} losschicken` : 'Fahrzeuge losschicken' }}</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 20px; padding: 16px; }
section { display: grid; gap: 8px; }
h3, p { margin: 0; }
.head { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.head > :first-child { flex: 1 1 220px; }
.filters { display: flex; flex-wrap: wrap; gap: 6px; }
ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--line); border-radius: var(--radius); }
.choice { max-height: 320px; overflow-y: auto; }
li { display: flex; align-items: center; gap: 10px; padding: 8px 10px; }
li + li { border-top: 1px solid var(--line); }
li label { display: flex; flex: 1; align-items: center; gap: 10px; cursor: pointer; }
.words { display: grid; flex: 1; justify-items: start; min-width: 0; overflow-wrap: anywhere; }
.others { border: 1px solid var(--line); border-radius: var(--radius); }
.others ul { border: 0; border-top: 1px solid var(--line); border-radius: 0; }
.others details + details { border-top: 1px solid var(--line); }
summary { padding: 8px 10px; background: var(--surface-2); cursor: pointer; }
.lights { display: flex; align-items: center; gap: 6px; margin-right: auto; }
.far { white-space: nowrap; font-variant-numeric: tabular-nums; }
.field { display: grid; gap: 4px; }
.manage { padding-top: 16px; border-top: 1px solid var(--line); justify-items: start; }
.manage .head { width: 100%; }
form.head { align-items: end; }
</style>
