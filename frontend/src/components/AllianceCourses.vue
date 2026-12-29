<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { followsAt, isOpen, ownIn } from '@/lib/courses'
import { formatClock, formatDuration, formatNumber } from '@/lib/format'
import { trainingName } from '@/lib/staff'
import type { Building, OpenCourse } from '@/lib/types'
import { useStaff } from '@/staff'
import AllianceSchools from './AllianceSchools.vue'
import CoursePicker from './CoursePicker.vue'
import FollowSelect from './FollowSelect.vue'

/** Alle offenen Lehrgänge des Verbunds. Hier meldet jeder seine Leute direkt an. */
const game = useGame()
const { members, loaded, reload } = useStaff()
const courses = ref<OpenCourse[]>()
const failed = ref(false)
const opened = ref<number>()
const busy = ref(false)
let request = 0
async function load() {
  const current = ++request
  const result = await game.attempt(() => api.allianceCourses())
  if (current !== request) return
  failed.value = !result
  if (result) courses.value = result
}
watch(() => game.schoolsVersion, load, { immediate: true })
// Während einer Unterbrechung kann eine Meldung verloren gehen.
watch(() => game.connected, (connected) => connected && void load())

const rows = computed(() => (courses.value ?? []).filter((c) => isOpen(c, game.now)).map((course) => ({
  course,
  training: game.trainings.find((t) => t.key === course.training),
  mine: course.userId === game.me?.id,
  own: ownIn(course, members.value).length,
  free: course.seats - course.participants,
  left: (new Date(course.startsAt).getTime() - game.now) / 1000,
})))
/** Im Preis steckt die Gebühr der Schule, sie gilt auch für den Folgelehrgang. */
function follows(course: OpenCourse) {
  const cost = game.trainings.find((t) => t.key === course.training)?.cost ?? course.price
  return followsAt(course, game.buildingType.get(course.typeId), game.trainings, Math.max(0, course.price - cost))
}
/** Eigene Schulen, um selbst etwas anzubieten. */
const schools = computed(() => [...game.buildings.values()].filter((b) => b.classrooms > 0 && (b.allianceId || b.userId === game.me?.id)))

async function run(action: () => Promise<Building | undefined>) {
  busy.value = true
  let done = false
  const building = await game.attempt(async () => {
    const result = await action()
    done = true
    return result
  })
  busy.value = false
  if (building) game.apply({ type: 'building.updated', at: '', data: building })
  void load()
  void reload()
  return done
}
async function submit(id: number, ids: number[], vehicleIds: number[], followUp?: string) {
  if (await run(() => api.joinCourse(id, ids, vehicleIds, followUp))) opened.value = undefined
}
</script>

<template>
  <div class="pane">
    <h3>Offene Lehrgänge</h3>
    <p v-if="!courses && failed" class="empty">Die Lehrgänge lassen sich gerade nicht laden. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
    <p v-else-if="!courses" class="empty">Lehrgänge werden geladen …</p>
    <p v-else-if="!rows.length" class="muted">Gerade ist kein Lehrgang für den Verbund offen.</p>
    <section v-for="{ course, training, mine, own, free, left } in rows" :key="course.id" class="card">
      <div class="row">
        <span class="what">
          <strong>{{ trainingName(course.training, game.trainings) }}</strong>
          <span class="muted">{{ course.school }}<template v-if="course.place">, {{ course.place }}</template> · {{ mine ? 'von dir' : `von ${course.organiser}` }}</span>
        </span>
        <span class="when"><span class="time">beginnt in {{ formatDuration(left) }}</span><span class="muted">um {{ formatClock(course.startsAt) }} Uhr</span></span>
        <span class="when">{{ free ? `${free} von ${course.seats} Plätzen frei` : 'ausgebucht' }}<span class="muted">{{ course.price ? `${formatNumber(course.price)} Credits je Person` : 'kostenlos' }}<template v-if="own"> · {{ own }} von dir</template></span></span>
        <span class="actions">
          <button v-if="own && !mine" class="btn btn-small" :disabled="busy" @click="run(() => api.leaveCourse(course.id))">Abmelden</button>
          <button v-if="free" class="btn btn-small" :class="{ 'btn-primary': opened !== course.id }" :aria-expanded="opened === course.id" @click="opened = opened === course.id ? undefined : course.id">{{ opened === course.id ? 'Doch nicht' : 'Leute anmelden' }}</button>
        </span>
      </div>
      <FollowSelect v-if="own" :course-id="course.id" :training="course.training" :offers="follows(course)" :members="members" @changed="reload" />
      <CoursePicker v-if="opened === course.id && training && free" :training="training" :members="members" :loaded="loaded" :seats="free" :price="course.price" :busy="busy" :follows="follows(course)" verb="anmelden" @submit="(ids, vehicleIds, followUp) => submit(course.id, ids, vehicleIds, followUp)">
        <p class="text muted">Das Fahrzeug bringt deine Leute zur Schule, wartet dort und fährt sie am Ende heim, bei einem Folgelehrgang erst danach. Es muss vor dem Beginn ankommen.</p>
      </CoursePicker>
    </section>

    <h3>Selbst einen Lehrgang anbieten</h3>
    <p v-if="schools.length" class="muted">Wähle in der Schule den Lehrgang und setze den Haken bei „Für den Verbund öffnen“.</p>
    <p v-else class="muted">Dafür brauchst du eine eigene Schule, eine des Verbunds oder einen freigegebenen Lehrsaal eines Mitglieds.</p>
    <div v-if="schools.length" class="row">
      <button v-for="school in schools" :key="school.id" class="btn btn-small" @click="game.dialog = { kind: 'building', id: school.id }">{{ school.name }}</button>
    </div>

    <AllianceSchools />
  </div>
</template>

<style scoped>
.card > .row { gap: 8px 18px; }
.what { flex: 1 1 240px; display: grid; }
.when { flex: 0 1 215px; display: grid; }
.time { white-space: nowrap; font-variant-numeric: tabular-nums; }
.actions { display: flex; flex-wrap: wrap; gap: 6px; margin-left: auto; }
.text { padding: 0 10px 10px; margin: 0; }
</style>
