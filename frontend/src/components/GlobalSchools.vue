<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { followsIn, isOpen, ownIn } from '@/lib/courses'
import { formatClock, formatDuration, formatNumber, formatSpan } from '@/lib/format'
import { trainingName } from '@/lib/staff'
import type { GlobalSession } from '@/lib/types'
import { useStaff } from '@/staff'
import BaseDialog from './BaseDialog.vue'
import CoursePicker from './CoursePicker.vue'
import FollowSelect from './FollowSelect.vue'

/** Schulen des Teams. Ihre Lehrgänge beginnen von selbst, jeder Platz kostet Credits. */
const props = defineProps<{ start?: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const { members, loaded, reload } = useStaff()
const busy = ref(false)
const text = ref('')
const chosen = ref(props.start)
const joining = ref<number>()

const schools = computed(() => game.world.globalSchools)
const school = computed(() => schools.value.find((s) => s.id === chosen.value) ?? schools.value[0])
const follows = computed(() => (school.value?.active ? followsIn(school.value.plans, game.trainings) : []))
const own = (c: GlobalSession) => ownIn(c, members.value).length
/** Offene Termine und alles, wo eigene Leute sitzen. Je Lehrgang reicht der nächste, spätere öffnen sich bei Bedarf. */
const rows = computed(() => {
  const needle = text.value.trim().toLowerCase()
  const seen = new Set<string>()
  return (school.value?.courses ?? []).filter((c) => {
    const first = isOpen(c, game.now) && !seen.has(c.training)
    if (first) seen.add(c.training)
    return first || own(c)
  }).map((c) => ({ course: c, training: game.trainings.find((t) => t.key === c.training), name: trainingName(c.training, game.trainings), own: own(c), open: isOpen(c, game.now) }))
    .filter((r) => r.name.toLowerCase().includes(needle)).sort((a, b) => Number(!!b.own) - Number(!!a.own) || a.name.localeCompare(b.name, 'de'))
})
const secondsTo = (iso: string) => Math.max(0, (new Date(iso).getTime() - game.now) / 1000)
const length = (c: GlobalSession) => (new Date(c.endsAt).getTime() - new Date(c.startsAt).getTime()) / 1000

async function run(action: () => Promise<unknown>, done: string) {
  busy.value = true
  const result = await game.attempt(async () => {
    await action()
    return true
  })
  busy.value = false
  if (result) {
    joining.value = undefined
    game.toast(done)
  }
  void reload()
}
</script>

<template>
  <BaseDialog title="Schulen für alle" wide @close="emit('close')">
    <div class="head">
      <p class="muted">Hier lernen deine Leute auch ohne eigene Schule. Die Lehrgänge beginnen von selbst zur angegebenen Zeit.</p>
      <div class="bar">
        <label v-if="schools.length > 1">Schule
          <select class="input" :value="school?.id" @change="chosen = Number(($event.target as HTMLSelectElement).value)">
            <option v-for="s in schools" :key="s.id" :value="s.id">{{ s.name }}{{ s.place ? `, ${s.place}` : '' }}</option>
          </select>
        </label>
        <label>Lehrgang suchen <input v-model="text" class="input" type="search" placeholder="Zum Beispiel Atemschutz" /></label>
      </div>
    </div>
    <template v-if="school">
      <h3>{{ school.name }} <small class="muted">{{ school.place }}</small></h3>
      <p v-if="!school.active" class="note">Diese Schule nimmt keine neuen Anmeldungen mehr an.</p>
      <article v-for="{ course, training, name, own: mine, open } in rows" :key="course.id" :class="{ mine }">
        <div class="row">
          <div class="what">
            <strong>{{ name }}</strong>
            <span v-if="mine" class="badge">{{ mine }} von dir</span>
            <span class="muted">Dauer {{ formatSpan(length(course)) }} · {{ course.participants }} von {{ course.seats }} Plätzen belegt</span>
            <FollowSelect v-if="mine" class="after" :course-id="course.id" :training="course.training" :offers="follows" :members="members" @changed="reload" />
          </div>
          <div class="when">
            <template v-if="open"><b>Beginn {{ formatClock(course.startsAt) }} Uhr</b><span class="muted">in {{ formatDuration(secondsTo(course.startsAt)) }}</span></template>
            <template v-else><b>Unterricht</b><span class="muted">noch {{ formatDuration(secondsTo(course.endsAt)) }}</span></template>
          </div>
          <div class="price"><b>{{ formatNumber(course.price) }}</b><span class="muted">Credits je Person</span></div>
          <div class="do">
            <button v-if="open && school.active && training && course.participants < course.seats" class="btn" :class="{ 'btn-primary': joining !== course.id }" :aria-expanded="joining === course.id" :aria-label="`${name}: Leute anmelden`" @click="joining = joining === course.id ? undefined : course.id">{{ joining === course.id ? 'Doch nicht' : 'Anmelden' }}</button>
            <button v-if="open && mine" class="btn" :disabled="busy" @click="run(() => api.leaveCourse(course.id), 'Abgemeldet, du bekommst deine Credits zurück')">Abmelden</button>
          </div>
        </div>
        <div v-if="joining === course.id && training" class="picker">
          <p>{{ training.description }}</p>
          <CoursePicker :training="training" :members="members" :loaded="loaded" :seats="course.seats - course.participants" :price="course.price" :busy="busy" :follows="follows" verb="anmelden" @submit="(ids, vehicles, followUp) => run(() => api.joinCourse(course.id, ids, vehicles, followUp), 'Angemeldet, deine Leute sind unterwegs')">
            <p class="muted hint">Das Fahrzeug bringt alle zur Schule, wartet dort und fährt sie am Ende heim. Ein Folgelehrgang beginnt hier zum nächsten festen Termin, so lange bleiben alle an der Schule. Dauert der Weg länger als bis zum Beginn, kommen deine Leute in den nächsten passenden Termin. Bis zum Beginn kannst du kostenlos abmelden.</p>
          </CoursePicker>
        </div>
      </article>
      <p v-if="!rows.length" class="empty">{{ text ? 'Kein Lehrgang passt zur Suche.' : 'Gerade steht hier kein Lehrgang an.' }}</p>
    </template>
    <p v-else class="empty">Zurzeit gibt es keine Schulen für alle.</p>
  </BaseDialog>
</template>

<style scoped>
.head { display: grid; gap: 10px; padding: 12px 14px; }
.head p { margin: 0; }
.bar { display: flex; flex-wrap: wrap; gap: 10px; }
.bar label { flex: 1 1 220px; display: grid; gap: 4px; }
h3 { padding: 6px 14px 10px; font-size: 22px; }
h3 small { margin-left: 6px; font: 400 14px var(--font-body); }
.note { margin: 0; padding: 0 14px 10px; color: var(--fms-3); }
article { border-top: 1px solid var(--line); }
article.mine { box-shadow: inset 4px 0 0 var(--text); background: var(--surface-2); }
.row { display: grid; grid-template-columns: minmax(0, 1fr) 150px 120px 120px; align-items: center; gap: 6px 14px; padding: 10px 14px; }
.what { display: flex; flex-wrap: wrap; align-items: baseline; gap: 2px 8px; }
.what strong { color: #fff; font: 700 18px/1.2 var(--font-head); }
.what .muted { flex-basis: 100%; }
.after { flex-basis: 100%; }
.badge { padding: 0 7px; border-radius: var(--radius); background: var(--text); color: #1c1c1d; font-size: 13px; font-weight: 600; }
.when, .price { display: grid; font-variant-numeric: tabular-nums; }
.when .muted, .price .muted { font-size: 13px; }
.do { display: grid; gap: 6px; }
.picker { padding: 4px 4px 6px; background: var(--surface-2); }
.picker p { margin: 0; padding: 0 10px 10px; }
@media (max-width: 720px) {
  .row { grid-template-columns: 1fr 1fr; }
  .what, .do { grid-column: 1 / -1; }
}
</style>
