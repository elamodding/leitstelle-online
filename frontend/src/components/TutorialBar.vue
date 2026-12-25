<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { api } from '@/lib/api'
import { isUnfinished, remaining } from '@/lib/construction'
import { formatDuration } from '@/lib/format'
import { NEXT_LESSONS } from '@/lib/guide'
import { START_OPTIONS, TUTORIAL_PART, TUTORIAL_PARTS, starterVehicles } from '@/lib/tutorial'
import GuidePicture from './GuidePicture.vue'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const guide = useGuide()
const own = computed(() => guide.own)
const missions = computed(() => guide.missions)
const step = computed(() => guide.step)
const station = computed(() => own.value.find((b) => b.slots > 0))
const site = computed(() => own.value.find(isUnfinished))
/** Welche Lektion läuft oder als Nächstes kommt, sobald der erste Einsatz geschafft ist. */
const lesson = computed(() => guide.lesson ?? guide.next)
const place = computed(() => NEXT_LESSONS.findIndex((l) => l.key === lesson.value?.key))
const part = computed(() => TUTORIAL_PART[step.value])
/** Die gewählte Organisation: erst nach der Stelle auf der Karte, dann nach der Wache. */
const type = computed(() => {
  const building = station.value ?? site.value
  return building ? game.buildingType.get(building.typeId) : game.placing?.kind === 'building' ? game.placing.type : undefined
})
const option = computed(() => START_OPTIONS.find((o) => o.org === type.value?.org))
const firstVehicle = computed(() => (type.value && starterVehicles(type.value, game.vehicleTypes)[0]?.name) ?? 'ein erstes Fahrzeug')
const volunteers = computed(() => station.value?.volunteer)

const message = computed<{ title: string; text: string }>(() => {
  switch (step.value) {
    case 'station':
      return game.placing
        ? { title: 'Such dir einen Standort', text: 'Suche oben deinen Ort oder zoome in die Karte. Tippe dann auf die Stelle, an der die Wache stehen soll. Einsätze entstehen in ihrer Umgebung.' }
        : { title: 'Willkommen in deiner Leitstelle!', text: 'Feuerwehr, Polizei, THW oder Rettungsdienst: Womit du anfängst, entscheidest du.' }
    case 'build':
      return { title: `Deine Wache ist in ${formatDuration(remaining(site.value!.constructions[0]!, game.now))} fertig`, text: 'Bauen braucht Zeit, abkürzen kostet sonst Credits. Dein erstes Gebäude stellst du kostenlos sofort fertig.' }
    case 'vehicle':
      return { title: 'Deine Wache braucht ein Fahrzeug', text: `Zum Anfang passt: ${firstVehicle.value}. Welche Besatzung und Ausbildung es braucht, steht dabei.` }
    case 'wait':
      return game.me?.gameSpeed === 0
        ? { title: 'Das Spiel ist pausiert', text: 'Schalte in der Einsatzliste die Geschwindigkeit wieder ein, dann kommen Einsätze.' }
        : { title: 'Gleich geht der erste Einsatz ein', text: 'Er erscheint auf der Karte und in der Einsatzliste. Bis dahin kannst du dir deine Wache ansehen.' }
    case 'alarm':
      return { title: 'Ein Einsatz wartet!', text: 'Öffne ihn: Oben steht, was gebraucht wird. Hake rechts dein Fahrzeug an und drücke „Alarmieren“.' }
    case 'transport':
      return { title: 'Status 5: Dein Fahrzeug möchte sprechen', text: 'Klicke die rote Meldung im Funk an. Dein Fahrzeug schildert dir die Lage oder fragt, wohin es Patienten oder Festgenommene bringen soll.' }
    case 'scene':
      return { title: 'An der Einsatzstelle', text: option.value?.scene ?? 'Im Einsatzfenster siehst du, wie weit die Arbeit ist.' }
    default:
      return { title: 'Alarmiert!', text: volunteers.value
        ? 'Deine Ehrenamtlichen fahren erst zur Wache, dann rückt das Fahrzeug aus. Auf der Karte kannst du es anklicken und verfolgen.'
        : 'Deine Leute gehen zum Fahrzeug und rücken gleich aus. Auf der Karte kannst du es anklicken und verfolgen.' }
  }
})

const busy = ref(false)
async function finish() {
  const building = site.value
  const work = building?.constructions[0]
  if (!building || !work) return
  busy.value = true
  const result = await game.attempt(() => api.skipConstruction(building, work.id))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
function chooseAgain() {
  game.placing = null
  game.dialog = { kind: 'start' }
}
function openMission() {
  const mission = missions.value.find((m) => step.value === 'alarm' || m.vehicleIds.length) ?? missions.value[0]
  if (mission) game.dialog = { kind: 'mission', id: mission.id }
}
</script>

<template>
  <section v-if="lesson" class="tutorial lesson" aria-label="Lektionen">
    <GuidePicture class="thumb" :name="lesson.picture" />
    <div class="text" role="status">
      <strong>{{ guide.lesson ? lesson.title : `Nächste Lektion: ${lesson.title}` }}</strong>
      <p>{{ guide.lesson ? 'Folge dem gelben Pfeil.' : lesson.summary }}</p>
    </div>
    <ol v-if="place >= 0" :aria-label="`Lektion ${place + 1} von ${NEXT_LESSONS.length}`">
      <li v-for="l in NEXT_LESSONS" :key="l.key" class="dot" :class="{ done: guide.learned(l.key) }" :aria-current="l.key === lesson.key ? 'step' : undefined" :title="l.title" />
    </ol>
    <div class="buttons">
      <button v-if="guide.lesson" class="btn" @click="guide.finish">Lektion beenden</button>
      <template v-else>
        <button class="btn btn-primary glow" @click="guide.start(lesson.key)">Zeig es mir</button>
        <button class="btn" @click="game.dialog = { kind: 'tour' }">Alle Lektionen</button>
        <button class="btn btn-quiet" @click="guide.dismiss">Ausblenden</button>
      </template>
    </div>
  </section>
  <section v-else class="tutorial" :class="option && `org-${option.org}`" aria-label="Einführung">
    <OrgIcon v-if="option" class="icon" :org="option.org" :size="24" />
    <div class="text" role="status">
      <strong>{{ message.title }}</strong>
      <p>{{ message.text }}</p>
    </div>
    <ol :aria-label="`Schritt ${part + 1} von ${TUTORIAL_PARTS.length}`">
      <li v-for="(name, i) in TUTORIAL_PARTS" :key="name" :class="{ done: i < part }" :aria-current="i === part ? 'step' : undefined">{{ name }}</li>
    </ol>
    <div class="buttons">
      <button v-if="step === 'station' && !game.placing" class="btn btn-primary" data-guide="bar-start" @click="game.dialog = { kind: 'start' }">Organisation wählen</button>
      <button v-else-if="step === 'station'" class="btn" @click="chooseAgain">Andere Wahl</button>
      <button v-else-if="step === 'build' && own.length === 1" class="btn" :disabled="busy" @click="finish">Sofort fertigstellen</button>
      <button v-else-if="step === 'vehicle' && station" class="btn" @click="game.dialog = { kind: 'shop', id: station.id }">Fahrzeug kaufen</button>
      <button v-else-if="missions.length && part >= 3" class="btn" @click="openMission">Einsatz öffnen</button>
      <button class="btn btn-quiet" aria-label="Einführung beenden" @click="guide.dismiss">Beenden</button>
    </div>
  </section>
</template>

<style scoped>
.tutorial { --org: var(--brand-red); display: grid; grid-template-columns: auto 1fr auto auto; align-items: center; gap: 8px 16px; padding: 10px 16px; background: var(--surface-2); border-bottom: 1px solid var(--line); border-left: 5px solid var(--org); }
.tutorial.org-fire { --org: var(--org-fire); }
.tutorial.org-ems { --org: var(--org-ems); }
.tutorial.org-police { --org: var(--org-police); }
.tutorial.org-thw { --org: var(--org-thw); }
.text { grid-column: 2; max-width: 90ch; }
.text strong { color: #fff; font-size: 15px; }
ol { display: flex; gap: 4px; margin: 0; padding: 0; list-style: none; color: var(--text-muted); font-size: 12px; }
li { min-width: 74px; padding-top: 6px; border-top: 4px solid var(--border); }
li.done { border-color: var(--org); }
.lesson { --org: var(--guide); }
.thumb { width: 84px; }
li.dot { min-width: 22px; }
li[aria-current] { border-color: #fff; color: #fff; font-weight: 600; }
.buttons { display: flex; gap: 6px; }
@media (max-width: 1199px) { .tutorial { grid-template-columns: auto 1fr auto; } ol { grid-area: 2 / 1 / 3 / 4; } li { flex: 1; min-width: 0; } }
@media (max-width: 700px) {
  .tutorial { grid-template-columns: auto 1fr; padding: 10px 12px; }
  ol { grid-area: 1 / 1 / 2 / 3; }
  .thumb { display: none; }
  .lesson ol { display: none; }
  .lesson .text { grid-column: 1 / 3; }
  li { font-size: 0; padding: 0; }
  .buttons { grid-column: 1 / 3; }
  .buttons .btn { min-height: 40px; }
  .buttons .btn-primary { flex: 1; }
}
</style>
