<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { api } from '@/lib/api'
import { isUnfinished, remaining } from '@/lib/construction'
import { formatDuration } from '@/lib/format'
import { TERRAIN_HINTS } from '@/lib/orgs'
import { availableStarts, START_OPTIONS, TUTORIAL_PART, TUTORIAL_PARTS, starterVehicles } from '@/lib/tutorial'
import GoalProgress from './GoalProgress.vue'
import GuidePicture from './GuidePicture.vue'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const guide = useGuide()
const own = computed(() => guide.own)
const missions = computed(() => guide.missions)
const step = computed(() => guide.step)
const station = computed(() => own.value.find((b) => b.slots > 0))
const site = computed(() => own.value.find(isUnfinished))
/** Nach dem ersten Einsatz steht hier immer das nächste Ziel, während einer Lektion nur ihr Titel. */
const goal = computed(() => guide.next)
const number = computed(() => guide.goals.findIndex((g) => g.key === goal.value?.key) + 1)
function show() {
  if (goal.value?.lesson) guide.start(goal.value.lesson)
  else if (goal.value?.open) game.dialog = { kind: goal.value.open.kind, tab: goal.value.open.tab }
}
const part = computed(() => TUTORIAL_PART[step.value])
/** Die gewählte Organisation: erst nach der Stelle auf der Karte, dann nach der Wache. */
const type = computed(() => {
  const building = station.value ?? site.value
  return building ? game.buildingType.get(building.typeId) : game.placing?.kind === 'building' ? game.placing.type : undefined
})
const option = computed(() => START_OPTIONS.find((o) => o.org === type.value?.org))
const firstVehicle = computed(() => (type.value && starterVehicles(type.value, game.vehicleTypes)[0]?.name) ?? 'ein erstes Fahrzeug')
const choices = computed(() => availableStarts(game.buildingTypes, game.vehicleTypes, game.equipmentTypes, !!game.me?.practice).length)
/** Wasser-, Berg- und Seenotrettung gehen nicht überall. */
const terrain = computed(() => (type.value?.capacity.terrain ? ` Wichtig: ${type.value.name} geht nur ${TERRAIN_HINTS[type.value.capacity.terrain]}.` : ''))
const volunteers = computed(() => station.value?.volunteer)

const message = computed<{ title: string; text: string }>(() => {
  switch (step.value) {
    case 'station':
      return game.placing && game.me?.practice
        ? { title: 'Such dir einen Bauplatz aus', text: 'Die gelben Schilder in Berlin sind freie Bauplätze. Tippe auf eines, dort entsteht deine Wache.' }
        : game.placing
        ? { title: 'Such dir einen Standort', text: 'Suche oben deinen Ort oder zoome in die Karte. Tippe dann auf die Stelle, an der die Wache stehen soll. Einsätze entstehen in ihrer Umgebung.' + terrain.value }
        : { title: 'Willkommen in deiner Leitstelle!', text: `Dir stehen ${choices.value} Organisationen zur Wahl. Womit du anfängst, entscheidest du.` }
    case 'build':
      return { title: `Deine Wache ist in ${formatDuration(remaining(site.value!.constructions[0]!, game.now))} fertig`, text: 'Bauen braucht Zeit, abkürzen kostet sonst Credits. ' + (game.me?.practice ? 'In der Übungsstadt geht es immer kostenlos.' : 'Dein erstes Gebäude stellst du kostenlos sofort fertig.') }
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
  <section v-if="guide.lesson" class="tutorial lesson" aria-label="Lektion">
    <GuidePicture class="thumb" :name="guide.lesson.picture" />
    <div class="text" role="status"><strong>{{ guide.lesson.title }}</strong><p>Folge dem gelben Pfeil.</p></div>
    <div class="buttons"><button class="btn" @click="guide.finish">Lektion beenden</button></div>
  </section>
  <section v-else-if="goal" class="tutorial goal" aria-label="Dein nächstes Ziel">
    <button class="number" title="Alle Ziele ansehen" :aria-label="`Ziel ${number} von ${guide.goals.length}, alle ansehen`" @click="game.dialog = { kind: 'goals' }"><b>{{ number }}</b>/{{ guide.goals.length }}</button>
    <Transition name="swap" mode="out-in">
      <div :key="goal.key" class="text" role="status"><strong>{{ goal.title }}</strong><p>{{ goal.text }}</p></div>
    </Transition>
    <GoalProgress :price="goal.price" />
    <div class="buttons">
      <button class="btn btn-primary" @click="show">{{ goal.open?.label ?? 'Zeig es mir' }}</button>
      <button class="btn" @click="game.dialog = { kind: 'goals' }">Alle Ziele</button>
    </div>
  </section>
  <section v-else-if="!guide.running" class="tutorial" aria-label="Übungsstadt">
    <div class="text" role="status"><strong>Übungsstadt Berlin</strong><p>Probier aus, was du willst, gespeichert wird nichts. Weitere Wachen baust du kostenlos sofort fertig.</p></div>
    <div class="buttons"><button class="btn btn-primary" @click="game.dialog = { kind: 'practice' }">Eigene Stadt beginnen</button></div>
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
      <button class="btn btn-quiet" aria-label="Einführung beenden" @click="game.me?.practice ? game.dialog = { kind: 'practice' } : guide.dismiss()">Beenden</button>
    </div>
  </section>
</template>

<style scoped>
.tutorial { --org: var(--brand-red); display: grid; grid-template-columns: auto 1fr auto auto; align-items: center; gap: 8px 16px; padding: 10px 16px; background: var(--surface-2); border-bottom: 1px solid var(--line); border-top: 3px solid var(--org); }
.tutorial.org-fire { --org: var(--org-fire); }
.tutorial.org-ems { --org: var(--org-ems); }
.tutorial.org-police { --org: var(--org-police); }
.tutorial.org-thw { --org: var(--org-thw); }
.text { grid-column: 2; max-width: 90ch; }
.text strong { color: #fff; font: 700 19px/1.2 var(--font-head); }
ol { display: flex; gap: 4px; margin: 0; padding: 0; list-style: none; color: var(--text-muted); font-size: 12px; }
li { min-width: 74px; padding-top: 6px; border-top: 4px solid var(--border); }
li.done { border-color: var(--org); }
.lesson { --org: var(--guide); }
.goal { --org: transparent; border-top: 0; }
.number { padding: 2px 10px; background: none; border: 0; border-right: 1px solid var(--line); color: var(--text-muted); font: 700 20px/1 var(--font-head); }
.number b { color: #fff; font-size: 30px; }
.number:hover { color: #fff; }
.swap-enter-active, .swap-leave-active { transition: opacity var(--calm), transform var(--calm) var(--ease); }
.swap-enter-from { opacity: 0; transform: translateY(10px); }
.swap-leave-to { opacity: 0; transform: translateY(-10px); }
.thumb { width: 84px; }
li[aria-current] { border-color: #fff; color: #fff; font-weight: 600; }
.buttons { display: flex; gap: 6px; }
@media (max-width: 1199px) { .tutorial:not(.goal) { grid-template-columns: auto 1fr auto; } ol { grid-area: 2 / 1 / 3 / 4; } li { flex: 1; min-width: 0; } }
@media (max-width: 700px) {
  .tutorial { grid-template-columns: auto 1fr; padding: 10px 12px; }
  ol { grid-area: 1 / 1 / 2 / 3; }
  .thumb { display: none; }
  .lesson .text { grid-column: 1 / 3; }
  .goal { grid-template-columns: auto 1fr; }
  .goal .text p { display: none; }
  .goal .money { grid-column: 1 / 3; }
  li { font-size: 0; padding: 0; }
  .buttons { grid-column: 1 / 3; }
  .buttons .btn { min-height: 40px; }
  .buttons .btn-primary { flex: 1; }
}
</style>
