<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { boardQuality, sectionState, ZONES } from '@/lib/board'
import { formatNumber } from '@/lib/format'
import type { BoardTask, MissionBoard, Puzzle, Vehicle } from '@/lib/types'
import { useMissionBoards } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import BoardPlan from './BoardPlan.vue'
import BoardPuzzle from './BoardPuzzle.vue'
import VehicleDrawing from './VehicleDrawing.vue'

/** Lagetafel: eigene Fahrzeuge per Ziehen oder Antippen auf die Abschnitte verteilen und Aufgaben übernehmen. */
const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const boards = useMissionBoards()
const mission = computed(() => game.missions.get(props.id))
const board = ref<MissionBoard>()
const puzzle = ref<Puzzle>()
const chosen = ref<number[]>([])
const over = ref<number>()
const busy = ref(false)

let latest = 0
async function load() {
  const id = ++latest
  try {
    const result = await api.missionBoard(props.id)
    if (id === latest) board.value = result
  } catch {
    // Der Einsatz ist zu Ende. Eine laufende Aufgabe bleibt sichtbar, ihr Ergebnis steht noch da.
    if (id === latest && !game.missions.has(props.id) && !puzzle.value) emit('close')
  }
}
/** Mein Teil kann sich auch ändern, wenn nur ein Fahrzeug kommt oder geht. */
const mine = computed(() => [...game.vehicles.values()].filter((v) => v.missionId === props.id && v.userId === game.me?.id && (v.status === 4 || v.status === 5)))
/** Bei globalen Lagen laden sonst alle Zuschauer im selben Augenblick neu. */
let timer: ReturnType<typeof setTimeout> | undefined
function renew() {
  timer ??= setTimeout(() => {
    timer = undefined
    void load()
  }, mission.value?.global ? 500 + Math.random() * 3500 : 300)
}
onBeforeUnmount(() => clearTimeout(timer))
watch(() => boards.changes[props.id], renew)
watch([() => mine.value.map((v) => v.id).join(), () => game.connected], () => void load(), { immediate: true })
watch(mission, (now) => !now && !puzzle.value && emit('close'))

const sectionOf = computed(() => new Map(board.value?.sections.flatMap((s, i) => s.vehicles.map((v) => [v, i] as const)) ?? []))
const free = computed(() => mine.value.filter((v) => !sectionOf.value.has(v.id)))
const inSection = (i: number) => mine.value.filter((v) => sectionOf.value.get(v.id) === i)
const others = (i: number) => (board.value?.sections[i]?.vehicles.length ?? 0) - inSection(i).length
const next = computed(() => Math.max(0, Math.ceil((new Date(board.value?.nextShiftAt ?? 0).getTime() - game.now) / 60_000)))
const zones = computed(() => ZONES[board.value?.theme ?? 'FIRE'])
const tasks = computed(() => board.value?.tasks.filter((t) => !t.done) ?? [])
const solved = computed(() => board.value?.tasks.filter((t) => t.done) ?? [])
const share = computed(() => (board.value ? boardQuality(board.value, game.now) : 0))
const quality = computed(() => Math.round(share.value * 100))
const taken = (t: BoardTask) => !!t.until && new Date(t.until).getTime() > game.now

function toggle(id: number) {
  chosen.value = chosen.value.includes(id) ? chosen.value.filter((v) => v !== id) : [...chosen.value, id]
}
async function place(ids: number[], section: number | null) {
  over.value = undefined
  // Die Auswahl bleibt stehen, bis die letzte Antwort da ist.
  if (busy.value) return
  const moving = ids.filter((id) => mine.value.some((v) => v.id === id) && (sectionOf.value.get(id) ?? null) !== section)
  chosen.value = []
  if (!moving.length) return
  busy.value = true
  latest++
  const result = await game.attempt(() => api.placeUnits(props.id, moving, section))
  busy.value = false
  if (result) board.value = result
}
function drag(event: DragEvent, vehicle: Vehicle) {
  if (!chosen.value.includes(vehicle.id)) chosen.value = [vehicle.id]
  event.dataTransfer?.setData('text/plain', String(vehicle.id))
}
async function take(task: BoardTask) {
  busy.value = true
  puzzle.value = await game.attempt(() => api.takeTask(task.id)) ?? undefined
  busy.value = false
}
function back() {
  puzzle.value = undefined
  if (!mission.value) emit('close')
  else void load()
}
</script>

<template>
  <BaseDialog wide :title="`Lagetafel${mission ? `: ${mission.keyword}` : ''}`" @close="emit('close')">
    <BoardPuzzle v-if="puzzle" :key="puzzle.id" :start="puzzle" :ended="!mission" @close="back" />
    <div v-else-if="board" class="board">
      <p v-if="board.news" class="news" role="status"><b>{{ board.sections[board.news.section]?.label }}:</b> {{ board.news.text }} <span v-if="next" class="muted">Nächste Meldung in etwa {{ next }} min</span></p>
      <div class="plan">
        <BoardPlan class="map" :theme="board.theme" />
        <div v-for="(section, i) in board.sections" :key="i" class="zone" :class="[sectionState(section), { over: over === i, target: chosen.length, hot: board.news?.section === i }]"
          :style="{ '--x': `${zones[i]![0]}%`, '--y': `${zones[i]![1]}%` }" @dragover.prevent="over = i" @dragleave="over === i && (over = undefined)" @drop.prevent="place(chosen, i)">
          <button type="button" class="drop" :disabled="!chosen.length || busy" :aria-label="`${section.label}: ${section.vehicles.length} von ${section.needed} Fahrzeugen${chosen.length ? ', Auswahl hierher schicken' : ''}`" @click="place(chosen, i)">
            <b>{{ section.label }}</b><span class="count">{{ section.vehicles.length }} / {{ section.needed }}</span>
          </button>
          <div v-if="section.vehicles.length" class="units">
            <button v-for="v in inSection(i)" :key="v.id" type="button" class="unit" :class="{ on: chosen.includes(v.id) }" draggable="true" :aria-pressed="chosen.includes(v.id)" :title="v.callsign" @dragstart="drag($event, v)" @click="toggle(v.id)">{{ game.typeOf(v)?.shortName }}</button>
            <span v-if="others(i)" class="unit other">{{ others(i) }} {{ others(i) === 1 ? 'anderes' : 'andere' }}</span>
          </div>
        </div>
      </div>

      <aside>
        <section @dragover.prevent @drop.prevent="place(chosen, null)">
          <h3>Frei an der Einsatzstelle <b>{{ free.length }}</b></h3>
          <p v-if="chosen.length" class="hint">{{ chosen.length }} ausgewählt. Tippe jetzt auf einen Abschnitt.<button v-if="chosen.some((id) => sectionOf.has(id))" class="btn btn-small" @click="place(chosen, null)">Herausnehmen</button></p>
          <p v-else class="muted">{{ mine.length ? 'Zieh Fahrzeuge auf den Plan oder tippe erst das Fahrzeug und dann den Abschnitt an.' : 'Du hast hier gerade kein Fahrzeug vor Ort.' }}</p>
          <ul v-if="free.length" class="free">
            <li v-for="v in free" :key="v.id"><button type="button" :class="{ on: chosen.includes(v.id) }" draggable="true" :aria-pressed="chosen.includes(v.id)" @dragstart="drag($event, v)" @click="toggle(v.id)">
              <VehicleDrawing v-if="game.typeOf(v)" class="look" :type="game.typeOf(v)!" :max-water="0" :height="30" /><span><b>{{ game.typeOf(v)?.shortName }}</b> {{ v.callsign }}</span>
            </button></li>
          </ul>
        </section>

        <section>
          <h3>Aufgaben</h3>
          <ul v-if="tasks.length" class="tasks">
            <li v-for="t in tasks" :key="t.id">
              <span><b>{{ t.label }}</b><small v-if="taken(t)" class="muted">{{ t.mine ? 'Von dir übernommen' : `${t.by} arbeitet daran` }}</small></span>
              <button class="btn btn-small btn-primary" :disabled="busy || taken(t) && !t.mine" @click="take(t)">{{ taken(t) && t.mine ? 'Weitermachen' : 'Übernehmen' }}</button>
            </li>
          </ul>
          <p v-else class="muted">Gerade keine. Neue kommen mit den Lagemeldungen.</p>
          <p class="muted">{{ board.tasksLeft ? `Jede gelöste Aufgabe bringt ${formatNumber(board.taskCredits)} Credits${mission?.major ? ' und verkürzt die Arbeit für alle' : ''}.` : 'Für heute hast du alle bezahlten Aufgaben gelöst.' }}</p>
          <p v-if="solved.length" class="muted">Schon gelöst: {{ solved.length }}</p>
        </section>

        <section>
          <h3>Zuschlag</h3>
          <div class="meter" role="img" :aria-label="`Bisher zu ${quality} Prozent richtig besetzt`"><i :style="{ width: `${quality}%` }" /></div>
          <p>Bisher waren die Abschnitte zu <b>{{ quality }} %</b> richtig besetzt. Das sind <b>{{ formatNumber(Math.round(board.bonusPercent * share * 10) / 10) }} %</b> mehr Credits, möglich sind {{ board.bonusPercent }} %.</p>
          <p class="muted">Ohne Lagetafel verlierst du nichts, dann fehlt nur der Zuschlag.</p>
        </section>
      </aside>
    </div>
    <p v-else class="muted wait">Die Lagetafel wird geladen …</p>
    <template v-if="mission" #footer><button class="btn" @click="game.dialog = { kind: 'mission', id }">Zum Einsatz</button></template>
  </BaseDialog>
</template>

<style scoped>
.board { display: grid; grid-template: auto minmax(0, 1fr) / minmax(0, 1fr) 330px; height: 100%; }
.news { grid-column: 1 / -1; margin: 0; padding: 9px 14px; border-left: 4px solid var(--brand-red); background: var(--surface-2); }
.plan, aside { grid-row: 2; }
.plan { position: relative; min-height: 440px; overflow: hidden; }
.map { position: absolute; inset: 0; }
.zone { position: absolute; left: var(--x); top: var(--y); display: grid; width: clamp(150px, 25%, 230px); border: 2px solid var(--state); background: rgb(20 20 20 / 88%); transform: translate(-50%, -50%); transition: background-color var(--quick); }
.calm { --state: #6a6a6e; }
.full { --state: #40a857; }
.short { --state: var(--fms-3); }
.hot { box-shadow: 0 0 0 3px rgb(227 18 27 / 70%); }
.target .drop:hover, .over { background: #3a3a3d; }
.drop { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 44px; padding: 6px 10px; border: 0; background: none; color: #fff; font: 600 17px/1.1 var(--font-head); text-align: left; }
.target .drop { cursor: pointer; }
.drop:disabled { opacity: 1; }
.count { flex: none; padding: 2px 7px; background: var(--state); color: #111; font-variant-numeric: tabular-nums; }
.calm .count { color: #fff; }
.units { display: flex; flex-wrap: wrap; gap: 4px; max-height: 96px; padding: 0 8px 8px; overflow-y: auto; }
.unit { min-height: 28px; padding: 2px 8px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-3); color: #fff; font-weight: 600; cursor: grab; }
.other { border-style: dashed; background: none; color: var(--text-muted); font-weight: 400; cursor: default; }
.on, .free .on { outline: 2px solid #fff; background: var(--brand-red); }
aside { display: grid; gap: 22px; align-content: start; padding: 14px 16px 130px; overflow-y: auto; background: var(--surface-1); }
aside section { display: grid; gap: 8px; }
h3, p { margin: 0; }
h3 { font-size: 20px; }
h3 b { color: var(--text-muted); }
.hint { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 6px 10px; background: var(--surface-3); }
ul { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
.free { max-height: 300px; overflow-y: auto; padding: 2px; }
.free button { display: grid; grid-template-columns: 62px minmax(0, 1fr); align-items: center; gap: 10px; width: 100%; padding: 6px 8px; border: 0; background: var(--surface-2); color: var(--text); text-align: left; cursor: grab; }
.free button:hover { background: var(--surface-3); }
.look { width: 62px; }
.tasks li { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 8px 10px; background: var(--surface-2); }
.tasks span { display: grid; min-width: 0; }
.meter { height: 12px; background: var(--track); }
.meter i { display: block; height: 100%; background: #40a857; transition: width 0.4s; }
.wait { padding: 20px; }
@media (max-width: 1000px) {
  .board { display: flex; flex-direction: column; height: auto; }
  aside { overflow: visible; }
}
@media (max-width: 640px) {
  /* Am Handy untereinander, der Plan ist dann nur noch Hintergrund. */
  .plan { display: grid; gap: 6px; min-height: 0; padding: 10px; }
  .map { opacity: 0.5; }
  .zone { position: relative; left: 0; top: 0; width: 100%; transform: none; }
  .free { max-height: none; }
}
</style>
