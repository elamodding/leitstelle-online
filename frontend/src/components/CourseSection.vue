<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { carrierProblem, courseSeconds, isAway, isHome, isOpen, missingFor, ownIn, schoolKeys, WAITS } from '@/lib/courses'
import { formatClock, formatDuration, formatNumber } from '@/lib/format'
import { factorOf } from '@/lib/rewards'
import { trainingName, usefulAt } from '@/lib/staff'
import type { Building, Course, Member, School, Vehicle } from '@/lib/types'

/** Lehrgänge einer Schule, auch der eines anderen Mitglieds. Teilnehmer können aus mehreren Wachen kommen. */
const props = defineProps<{ school: Building | School; members: Member[]; loaded: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const text = ref('')
const selected = ref(new Set<number>())
const wait = ref(0)
const waits = computed(() => WAITS.filter((w) => w.minutes <= game.limits.courseMaxWait))
const shared = ref(true)

const allianceId = computed(() => ('allianceId' in props.school ? props.school.allianceId : undefined))
const mine = computed(() => !allianceId.value && props.school.userId === game.me?.id)
const guest = computed(() => !allianceId.value && !mine.value)
const inAlliance = computed(() => !!game.alliance)
/** Lehrsäle, die dieser Spieler belegen darf. */
const rooms = computed(() => (guest.value ? props.school.sharedRooms : props.school.classrooms))
const taken = computed(() => (guest.value ? props.school.courses.filter((c) => c.userId !== props.school.userId).length : props.school.courses.length))

const offers = computed(() => {
  const keys = schoolKeys(game.buildingType.get(props.school.typeId), props.school.extensions)
  return game.trainings.filter((t) => t.active && keys.includes(t.school)).sort((a, b) => keys.indexOf(a.school) - keys.indexOf(b.school))
})
/** Schickt Leute in diesen offenen Lehrgang, statt einen neuen anzumelden. */
const joining = ref<number>()
const joined = computed(() => props.school.courses.find((c) => c.id === joining.value && isOpen(c, game.now)))
const chosenKey = ref(offers.value[0]?.key)
const training = computed(() => (joined.value
  ? game.trainings.find((t) => t.key === joined.value!.training)
  : offers.value.find((t) => t.key === chosenKey.value)))
/** Fahrzeuge, die die Teilnehmer ihrer Wache zur Schule bringen. */
const picked = ref(new Set<number>())
watch(() => training.value?.key, () => {
  selected.value = new Set()
  picked.value = new Set()
})
const seats = computed(() => props.school.seats - (joined.value?.participants ?? 0))
const full = computed(() => taken.value >= rooms.value)
const seconds = computed(() => (training.value
  ? courseSeconds(training.value, game.limits.courseFactor, factorOf(game.world.rewards, 'TRAINING', game.now)) : 0))
const perPerson = computed(() => {
  if (!training.value) return 0
  if (joined.value) return guest.value ? joined.value.price : training.value.cost
  return training.value.cost + (guest.value ? props.school.courseFee : 0)
})

const stationOf = (m: Member) => game.buildings.get(m.buildingId)
const vehicleOf = (m: Member) => game.vehicles.get(m.vehicleId ?? 0)
/** Wer diesen Lehrgang brauchen kann, auch wenn dafür noch etwas fehlt. */
const useful = computed(() => props.members.filter((m) => {
  const vehicle = vehicleOf(m)
  return training.value && !isAway(m) && !m.trainings.includes(training.value.key)
    && usefulAt(training.value, game.buildingType.get(stationOf(m)?.typeId ?? 0), [...game.vehicleTypes, ...game.equipmentTypes], game.trainings)
    && (!vehicle || isHome(vehicle))
}))
const available = computed(() => useful.value.filter((m) => training.value && !missingFor(training.value, m).length))
const waiting = computed(() => useful.value.length - available.value.length)
const requirements = computed(() => (training.value?.requires ?? []).map((key) => trainingName(key, game.trainings)).join(', '))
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
    const parked = [...game.vehicles.values()].filter((v) => v.buildingId === id && isHome(v) && !v.outOfService)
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
const price = computed(() => perPerson.value * chosen.value.length)

const secondsTo = (iso: string) => (new Date(iso).getTime() - game.now) / 1000
const organised = (c: Course) => c.userId === game.me?.id
const own = (c: Course) => ownIn(c, props.members).length
/** Vorzeitig beginnt der Veranstalter erst, wenn seine Leute an der Schule sind. Fremde Anfahrten prüft der Server. */
const startable = (c: Course) => isOpen(c, game.now) && organised(c) && ![...game.vehicles.values()].some((v) => v.courseId === c.id && v.arriveAt)
const joinable = (c: Course) => isOpen(c, game.now) && (organised(c) || c.shared) && c.participants < props.school.seats

function toggle(member: Member) {
  if (!selected.value.delete(member.id)) selected.value.add(member.id)
}

async function run(action: () => Promise<Building | undefined>) {
  busy.value = true
  let done = false
  const result = await game.attempt(async () => {
    const building = await action()
    done = true
    return building
  })
  busy.value = false
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  emit('changed')
  return done
}

async function submit() {
  const key = training.value?.key
  if (!key) return
  const ids = chosen.value.map((m) => m.id)
  const vehicleIds = carriers.value.map((v) => v.id)
  const target = joined.value
  const done = await run(() => (target ? api.joinCourse(target.id, ids, vehicleIds)
    : api.startCourse(props.school.id, { training: key, ids, vehicleIds, waitMinutes: wait.value, shared: wait.value > 0 && shared.value && inAlliance.value, fee: guest.value ? props.school.courseFee : undefined })))
  if (!done) return
  selected.value = new Set()
  picked.value = new Set()
  joining.value = undefined
}

/** Freigabe für den Verbund, nur bei der eigenen Schule. */
const sharedRooms = ref(props.school.sharedRooms)
const fee = ref(props.school.courseFee)
watch(() => [props.school.sharedRooms, props.school.courseFee] as const, ([r, f]) => {
  sharedRooms.value = r
  fee.value = f
})
const unsaved = computed(() => sharedRooms.value !== props.school.sharedRooms || fee.value !== props.school.courseFee)
const save = () => run(() => api.shareSchool(props.school.id, sharedRooms.value, Number(fee.value) || 0))
</script>

<template>
  <h3>Lehrgänge <span class="muted">{{ taken }} von {{ rooms }} {{ guest ? 'für den Verbund freien ' : '' }}{{ rooms === 1 ? 'Lehrsaal' : 'Lehrsälen' }} belegt</span></h3>
  <table v-if="school.courses.length" class="table cards">
    <thead><tr><th>Lehrgang</th><th class="num">Teilnehmer</th><th>Stand</th><th /></tr></thead>
    <tbody>
      <tr v-for="course in school.courses" :key="course.id">
        <td class="main">{{ trainingName(course.training, game.trainings) }}<small v-if="own(course)" class="muted">{{ own(course) }} von dir</small></td>
        <td class="num" data-label="Teilnehmer">{{ course.participants }} von {{ school.seats }}</td>
        <td>
          <template v-if="isOpen(course, game.now)">Anmeldung offen{{ course.shared ? ' für den Verbund' : '' }}, beginnt in {{ formatDuration(secondsTo(course.startsAt)) }}</template>
          <template v-else>Unterricht, noch {{ formatDuration(secondsTo(course.endsAt)) }}</template>
        </td>
        <td class="num">
          <button v-if="joinable(course)" class="btn btn-small" :disabled="busy" @click="joining = joining === course.id ? undefined : course.id">{{ joining === course.id ? 'Doch nicht' : 'Leute anmelden' }}</button>
          <button v-if="startable(course)" class="btn btn-small btn-primary" :disabled="busy" @click="run(() => api.beginCourse(course.id))">Jetzt beginnen</button>
          <button v-if="isOpen(course, game.now) && (organised(course) || own(course))" class="btn btn-small" :disabled="busy" @click="run(() => api.leaveCourse(course.id))">{{ organised(course) ? 'Absagen' : 'Abmelden' }}</button>
        </td>
      </tr>
    </tbody>
  </table>
  <p v-else class="empty">Gerade läuft kein Lehrgang.</p>

  <template v-if="joined || !guest || rooms">
    <h3>{{ joined ? `Anmelden: ${training?.name}` : 'Neuer Lehrgang' }}</h3>
    <p v-if="full && !joined" class="text note">Alle Lehrsäle sind belegt.</p>
    <template v-else>
      <div class="bar">
        <label v-if="!joined">Lehrgang
          <select v-model="chosenKey" class="input">
            <option v-for="t in offers" :key="t.key" :value="t.key">{{ t.name }}</option>
          </select>
        </label>
        <label v-if="!joined">Beginn
          <select v-model.number="wait" class="input">
            <option v-for="w in waits" :key="w.minutes" :value="w.minutes">{{ w.label }}</option>
          </select>
        </label>
        <label>Teilnehmer suchen <input v-model="text" class="input" type="search" placeholder="Name oder Wache" /></label>
      </div>
      <label v-if="!joined && wait && inAlliance" class="text check"><input v-model="shared" type="checkbox" /> Bis zum Beginn dürfen auch andere aus dem Verbund Leute schicken</label>
      <div v-if="training" class="text">
        <p>{{ training.description }}</p>
        <p v-if="requirements"><strong>Vorher nötig:</strong> {{ requirements }}</p>
        <p class="muted">
          <template v-if="joined">Beginn um {{ formatClock(joined.startsAt) }} Uhr</template>
          <template v-else>Dauer {{ formatDuration(seconds) }}</template>,
          {{ formatNumber(perPerson) }} Credits je Teilnehmer<template v-if="guest && !joined && school.courseFee"> (davon {{ formatNumber(school.courseFee) }} Gebühr der Schule)</template>,
          noch {{ seats }} {{ seats === 1 ? 'Platz' : 'Plätze' }}.
        </p>
      </div>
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
      <p class="text muted">Das Fahrzeug bringt alle zur Schule, egal wie weit sie weg ist, wartet dort im Status 6 und fährt sie danach heim. Bis dahin sind Fahrzeug und Teilnehmer für Einsätze gesperrt. Der Unterricht beginnt, sobald alle da sind, bis dahin kannst du kostenlos absagen. Soll die Schule länger auf weitere Teilnehmer warten, stell das bei „Beginn“ ein. Mit „Jetzt beginnen“ geht es früher los.</p>
      <div class="bar">
        <button class="btn btn-primary" :disabled="busy || !ready || chosen.length > seats || (game.me?.credits ?? 0) < price" @click="submit">
          {{ chosen.length }} {{ chosen.length === 1 ? 'Person' : 'Personen' }} {{ joined || wait ? 'anmelden' : 'zur Schule schicken' }} ({{ formatNumber(price) }} Credits)
        </button>
      </div>
    </template>
  </template>

  <template v-if="mine && inAlliance && game.limits.courseSharing">
    <h3>Lehrsäle für den Verbund</h3>
    <p class="text muted">Mitglieder deines Verbunds können in freigegebenen Lehrsälen eigene Lehrgänge starten. Die Gebühr bekommst du, sobald ein Lehrgang zu Ende ist.</p>
    <form class="bar" @submit.prevent="save">
      <label>Freigegebene Lehrsäle
        <select v-model.number="sharedRooms" class="input">
          <option v-for="n in school.classrooms + 1" :key="n" :value="n - 1">{{ n === 1 ? 'keine' : n - 1 }}</option>
        </select>
      </label>
      <label>Gebühr je Teilnehmer <input v-model.number="fee" class="input" type="number" min="0" :max="game.limits.courseMaxFee" step="1" /></label>
      <button class="btn save" :disabled="busy || !unsaved">Speichern</button>
    </form>
  </template>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
small { display: block; }
.bar { display: flex; flex-wrap: wrap; gap: 10px; padding: 0 10px 10px; }
.bar label { flex: 1 1 200px; display: grid; gap: 4px; }
.save { align-self: end; }
.text { padding: 0 10px 10px; }
.text p { margin: 0 0 4px; }
.check { display: flex; align-items: center; gap: 8px; }
.note { color: var(--fms-3); }
.people { max-height: 34vh; overflow: auto; margin: 0 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
fieldset { margin: 0; padding: 0 8px 8px; border: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 2px 10px; }
legend { padding: 8px 0 4px; font-weight: 600; color: #fff; }
.ride { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: center; gap: 6px 8px; padding-bottom: 4px; }
.ride .input { width: auto; max-width: 100%; }
.person { display: flex; align-items: center; gap: 6px; }
.person .muted { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
