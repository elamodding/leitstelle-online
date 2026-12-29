<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { courseSeconds, followsAt, isOpen, ownIn, schoolKeys, taughtAt, WAITS, type Follow } from '@/lib/courses'
import { formatClock, formatDuration, formatNumber } from '@/lib/format'
import { factorOf } from '@/lib/rewards'
import { trainingName } from '@/lib/staff'
import type { Building, Course, Member, School } from '@/lib/types'
import CoursePicker from './CoursePicker.vue'
import FollowSelect from './FollowSelect.vue'

/** Lehrgänge einer Schule, auch der eines anderen Mitglieds. Teilnehmer können aus mehreren Wachen kommen. */
const props = defineProps<{ school: Building | School; members: Member[]; loaded: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const picker = useTemplateRef('picker')
const wait = ref(0)
const waits = computed(() => WAITS.filter((w) => w.minutes <= game.limits.courseMaxWait))
/** Offen für den Verbund. Dafür muss die Schule etwas warten, sonst schafft es niemand rechtzeitig. */
const shared = ref(true)
const offered = computed({
  get: () => wait.value > 0 && shared.value,
  set: (on) => {
    shared.value = on
    if (on && !wait.value) wait.value = Math.max(...waits.value.map((w) => w.minutes).filter((m) => m <= 60))
  },
})

const allianceId = computed(() => ('allianceId' in props.school ? props.school.allianceId : undefined))
const mine = computed(() => !allianceId.value && props.school.userId === game.me?.id)
const guest = computed(() => !allianceId.value && !mine.value)
const inAlliance = computed(() => !!game.alliance)
/** Lehrsäle, die dieser Spieler belegen darf. */
const rooms = computed(() => (guest.value ? props.school.sharedRooms : props.school.classrooms))
const taken = computed(() => (guest.value ? props.school.courses.filter((c) => c.userId !== props.school.userId).length : props.school.courses.length))

const offers = computed(() => {
  const keys = schoolKeys(game.buildingType.get(props.school.typeId), props.school.extensions)
  return taughtAt(game.trainings.filter((t) => t.active), keys)
})
const follows = computed(() => followsAt(props.school, game.buildingType.get(props.school.typeId), game.trainings, guest.value ? props.school.courseFee : 0))
/** Schickt Leute in diesen offenen Lehrgang, statt einen neuen anzumelden. */
const joining = ref<number>()
const joined = computed(() => props.school.courses.find((c) => c.id === joining.value && isOpen(c, game.now)))
const chosenKey = ref(offers.value[0]?.key)
const training = computed(() => (joined.value
  ? game.trainings.find((t) => t.key === joined.value!.training)
  : offers.value.find((t) => t.key === chosenKey.value)))
const seats = computed(() => props.school.seats - (joined.value?.participants ?? 0))
const full = computed(() => taken.value >= rooms.value)
const seconds = computed(() => (training.value
  ? courseSeconds(training.value, game.limits.courseFactor, factorOf(game.world.rewards, 'TRAINING', game.now)) : 0))
const perPerson = computed(() => {
  if (!training.value) return 0
  if (joined.value) return guest.value ? joined.value.price : training.value.cost
  return training.value.cost + (guest.value ? props.school.courseFee : 0)
})

const secondsTo = (iso: string) => (new Date(iso).getTime() - game.now) / 1000
const organised = (c: Course) => c.userId === game.me?.id
const own = (c: Course) => ownIn(c, props.members).length
/** Vorzeitig beginnt der Veranstalter erst, wenn seine Leute an der Schule sind. Fremde Anfahrten prüft der Server. */
const startable = (c: Course) => isOpen(c, game.now) && organised(c) && ![...game.vehicles.values()].some((v) => v.courseId === c.id && v.arriveAt)
const joinable = (c: Course) => isOpen(c, game.now) && (organised(c) || c.shared) && c.participants < props.school.seats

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

async function submit(ids: number[], vehicleIds: number[], follow: Follow) {
  const key = training.value?.key
  if (!key) return
  const target = joined.value
  const done = await run(() => (target ? api.joinCourse(target.id, ids, vehicleIds, follow)
    : api.startCourse(props.school.id, { training: key, ids, vehicleIds, waitMinutes: wait.value, shared: offered.value && inAlliance.value, fee: guest.value ? props.school.courseFee : undefined, ...follow })))
  if (!done) return
  picker.value?.reset()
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
        <td class="main">{{ trainingName(course.training, game.trainings) }}<small v-if="own(course)" class="muted">{{ own(course) }} von dir</small>
          <FollowSelect v-if="own(course)" :course-id="course.id" :training="course.training" :offers="follows" :members="members" @changed="emit('changed')" />
        </td>
        <td class="num" data-label="Teilnehmer">{{ course.participants }} von {{ school.seats }}</td>
        <td>
          <template v-if="isOpen(course, game.now)">Anmeldung offen{{ course.shared ? ' für den Verbund' : '' }}, beginnt in {{ formatDuration(secondsTo(course.startsAt)) }}</template>
          <template v-else>Unterricht, noch {{ formatDuration(secondsTo(course.endsAt)) }}</template>
        </td>
        <td class="num">
          <button v-if="joinable(course)" class="btn btn-small" :disabled="busy" @click="joining = joining === course.id ? undefined : course.id">{{ joining === course.id ? 'Doch nicht' : 'Leute anmelden' }}</button>
          <button v-if="inAlliance && isOpen(course, game.now) && organised(course) && !course.shared" class="btn btn-small" :disabled="busy" @click="run(() => api.shareCourse(course.id))">Für den Verbund öffnen</button>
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
      <div v-if="!joined" class="bar">
        <label>Lehrgang
          <select v-model="chosenKey" class="input">
            <option v-for="t in offers" :key="t.key" :value="t.key">{{ t.name }}</option>
          </select>
        </label>
        <label>Beginn
          <select v-model.number="wait" class="input">
            <option v-for="w in waits" :key="w.minutes" :value="w.minutes">{{ w.label }}</option>
          </select>
        </label>
      </div>
      <label v-if="!joined && inAlliance && waits.length > 1" class="text check"><input v-model="offered" type="checkbox" /> Für den Verbund öffnen: Bis zum Beginn können alle Mitglieder Leute schicken</label>
      <div v-if="training" class="text">
        <p>{{ training.description }}</p>
        <p class="muted">
          <template v-if="joined">Beginn um {{ formatClock(joined.startsAt) }} Uhr</template>
          <template v-else>Dauer {{ formatDuration(seconds) }}</template>,
          {{ formatNumber(perPerson) }} Credits je Teilnehmer<template v-if="guest && !joined && school.courseFee"> (davon {{ formatNumber(school.courseFee) }} Gebühr der Schule)</template>,
          noch {{ seats }} {{ seats === 1 ? 'Platz' : 'Plätze' }}.
        </p>
      </div>
      <CoursePicker v-if="training" ref="picker" :training="training" :members="members" :loaded="loaded" :seats="seats" :price="perPerson" :busy="busy" :follows="follows" :verb="joined || wait ? 'anmelden' : 'zur Schule schicken'" @submit="submit">
        <p class="text muted">Das Fahrzeug bringt alle zur Schule, egal wie weit sie weg ist, wartet dort im Status 6 und fährt sie am Ende heim, bei einem Folgelehrgang erst danach. Bis dahin sind Fahrzeug und Teilnehmer für Einsätze gesperrt. Der Unterricht beginnt, sobald alle da sind, bis dahin kannst du kostenlos absagen. Soll die Schule länger auf weitere Teilnehmer warten, stell das bei „Beginn“ ein. Mit „Jetzt beginnen“ geht es früher los.</p>
      </CoursePicker>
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
</style>
