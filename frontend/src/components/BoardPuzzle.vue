<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api, ApiError } from '@/lib/api'
import { flows, openWay, turnPipe, wetPipes } from '@/lib/board'
import { formatNumber } from '@/lib/format'
import type { Puzzle } from '@/lib/types'

/** Eine Aufgabe der Lagetafel. Sie bleibt für kurze Zeit für diesen Spieler reserviert. */
const props = defineProps<{ start: Puzzle; /** Der Einsatz ist zu Ende. */ ended: boolean }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const puzzle = ref(props.start)
const busy = ref(false)
const result = ref<'solved' | 'failed' | 'gone'>()
const credits = ref(0)
const missed = ref(false)
const left = computed(() => Math.max(0, Math.ceil((new Date(puzzle.value.until).getTime() - game.now) / 1000)))
const clock = computed(() => `${Math.floor(left.value / 60)}:${String(left.value % 60).padStart(2, '0')}`)
const over = computed(() => !!result.value || !left.value)

const barriers = ref(new Set<number>())
const leak = computed(() => new Set(missed.value ? openWay(puzzle.value.cells, barriers.value, puzzle.value.width) : []))
function block(cell: number) {
  if (puzzle.value.cells[cell]) return
  missed.value = false
  const next = new Set(barriers.value)
  if (!next.delete(cell) && next.size < puzzle.value.limit) next.add(cell)
  barriers.value = next
}

/** Zählt weiter statt bei vier neu zu beginnen, sonst drehte sich das Stück sichtbar zurück. */
const turns = ref(props.start.cells.map(() => 0))
const pipes = computed(() => puzzle.value.cells.map((c, i) => turnPipe(c, turns.value[i]! % 4)))
const wet = computed(() => (puzzle.value.kind === 'PIPES' ? wetPipes(pipes.value, puzzle.value.width) : new Set<number>()))
function turn(cell: number) {
  if (over.value || busy.value) return
  turns.value = turns.value.map((t, i) => (i === cell ? t + 1 : t))
  if (flows(pipes.value, puzzle.value.width)) void send(turns.value.map((t) => t % 4))
}

const levels = ref<number[]>(props.start.people.map(() => 0))
const LEVELS = [[1, 'Rot'], [2, 'Gelb'], [3, 'Grün']] as const

const probed = computed(() => new Map(puzzle.value.probes.map((p) => [p.cell, p.distance])))
const found = ref<number>()

const ready = computed(() => (puzzle.value.kind === 'CORDON' ? barriers.value.size > 0 : levels.value.every((l) => l > 0)))
const place = (cell: number) => `Reihe ${Math.floor(cell / puzzle.value.width) + 1}, Spalte ${cell % puzzle.value.width + 1}`

async function send(answer: number[]) {
  busy.value = true
  const outcome = await game.attempt(async () => {
    try {
      return await api.answerTask(puzzle.value.id, answer)
    } catch (e) {
      // Beendet, in einem anderen Fenster gelöst oder abgelaufen.
      if (e instanceof ApiError && (e.status === 404 || e.status === 409)) {
        result.value = 'gone'
        return undefined
      }
      throw e
    }
  })
  busy.value = false
  if (!outcome) return
  if (outcome.solved) {
    credits.value = outcome.credits
    if (puzzle.value.kind === 'SEARCH') found.value = answer[0]
    result.value = 'solved'
  } else if (outcome.over) result.value = 'failed'
  else if (outcome.task) {
    puzzle.value = outcome.task
    missed.value = true
  }
}
const check = () => send(puzzle.value.kind === 'CORDON' ? [...barriers.value] : levels.value)
watch(() => props.ended, (ended) => ended && !busy.value && (result.value ??= 'gone'), { immediate: true })
watch(levels, () => (missed.value = false), { deep: true })

async function giveBack() {
  if (!over.value) await game.attempt(() => api.dropTask(puzzle.value.id))
  emit('close')
}
</script>

<template>
  <section class="puzzle" :class="puzzle.kind.toLowerCase()">
    <header>
      <h3>{{ puzzle.label }}</h3>
      <span v-if="!result" class="clock" :class="{ late: left < 30 }" role="timer">{{ clock }}</span>
    </header>

    <template v-if="puzzle.kind === 'CORDON'">
      <p>Niemand darf mehr bis zur Gefahrenstelle kommen. Sperre dafür die richtigen Straßen, du hast <b>{{ puzzle.limit }} Sperren</b>. Direkt neben der Gefahr kann niemand stehen.</p>
      <div class="grid" :style="{ '--n': puzzle.width }">
        <button v-for="(cell, i) in puzzle.cells" :key="i" type="button" :class="[['street', 'house', 'danger', 'near'][cell], { barrier: barriers.has(i), leak: leak.has(i) }]"
          :disabled="cell !== 0 || over || busy" :aria-pressed="barriers.has(i)" :aria-label="`${place(i)}: ${['Straße', 'Haus', 'Gefahrenstelle', 'zu nah'][cell]}${barriers.has(i) ? ', gesperrt' : ''}`" @click="block(i)">{{ cell === 2 ? '!' : '' }}</button>
      </div>
      <p class="muted">{{ barriers.size }} von {{ puzzle.limit }} Sperren gesetzt. Noch einmal antippen nimmt eine Sperre weg.</p>
    </template>

    <template v-else-if="puzzle.kind === 'PIPES'">
      <p>Dreh die Schlauchstücke durch Antippen, bis das Wasser vom <b>Hydranten links oben</b> beim <b>Löschfahrzeug rechts unten</b> ankommt.</p>
      <div class="supply">
        <span class="end">Hydrant</span>
        <div class="grid" :style="{ '--n': puzzle.width }">
          <button v-for="(cell, i) in puzzle.cells" :key="i" type="button" :class="{ wet: wet.has(i) }" :disabled="over || busy" :aria-label="`${place(i)} drehen${wet.has(i) ? ', führt Wasser' : ''}`" @click="turn(i)">
            <svg viewBox="0 0 40 40" :style="{ transform: `rotate(${turns[i]! * 90}deg)` }" aria-hidden="true"><path v-if="cell & 1" d="M20 20V0" /><path v-if="cell & 2" d="M20 20h20" /><path v-if="cell & 4" d="M20 20v20" /><path v-if="cell & 8" d="M20 20H0" /><circle cx="20" cy="20" r="6.5" /></svg>
          </button>
        </div>
        <span class="end last">Löschfahrzeug</span>
      </div>
    </template>

    <template v-else-if="puzzle.kind === 'TRIAGE'">
      <p>Teile die Verletzten nach Dringlichkeit ein. Es gelten nur diese Regeln, <b>von oben nach unten</b>:</p>
      <ol class="rules">
        <li><i class="l3" /> Kann gehen: <b>Grün</b></li>
        <li><i class="l1" /> Mehr als 30 oder weniger als 10 Atemzüge je Minute: <b>Rot</b></li>
        <li><i class="l1" /> Kein Puls am Handgelenk: <b>Rot</b></li>
        <li><i class="l1" /> Folgt einfachen Aufforderungen nicht: <b>Rot</b></li>
        <li><i class="l2" /> Alle anderen: <b>Gelb</b></li>
      </ol>
      <ul class="people">
        <li v-for="(p, i) in puzzle.people" :key="i" :class="`l${levels[i]}`">
          <b>{{ p.name }}</b><span>{{ p.finding }}</span>
          <small>{{ p.walks ? 'kann gehen' : 'kann nicht gehen' }} · {{ p.breaths }} Atemzüge · {{ p.pulse ? 'Puls tastbar' : 'kein Puls am Handgelenk' }} · {{ p.answers ? 'folgt Aufforderungen' : 'reagiert nicht auf Ansprache' }}</small>
          <div role="group" :aria-label="`Einstufung für ${p.name}`"><button v-for="[level, label] in LEVELS" :key="level" type="button" class="btn btn-small" :class="[`pick${level}`, { on: levels[i] === level }]" :aria-pressed="levels[i] === level" :disabled="over || busy" @click="levels[i] = level">{{ label }}</button></div>
        </li>
      </ul>
    </template>

    <template v-else>
      <p>Irgendwo hier wird jemand vermisst. Schick deine <b>{{ puzzle.limit }} Suchtrupps</b> los: Jeder meldet, wie viele Felder es von dort noch sind, waagerecht und senkrecht zusammengezählt.</p>
      <div class="grid" :style="{ '--n': puzzle.width }">
        <button v-for="i in puzzle.width * puzzle.width" :key="i" type="button" :class="{ probed: probed.has(i - 1), found: found === i - 1 }" :disabled="probed.has(i - 1) || over || busy" :aria-label="`${place(i - 1)}${probed.has(i - 1) ? `, noch ${probed.get(i - 1)} Felder entfernt` : ' absuchen'}`" @click="send([i - 1])">{{ found === i - 1 ? '✓' : probed.get(i - 1) ?? '' }}</button>
      </div>
      <p v-if="!result" class="muted">Noch {{ puzzle.attemptsLeft }} {{ puzzle.attemptsLeft === 1 ? 'Trupp' : 'Trupps' }}.</p>
    </template>

    <p v-if="result === 'solved'" class="end-note good" role="status"><b>Gelöst!</b> {{ credits ? `${formatNumber(credits)} Credits sind auf deinem Konto.` : 'Credits gibt es dafür heute nicht mehr, die Lage profitiert trotzdem.' }}</p>
    <p v-else-if="result === 'failed'" class="end-note" role="status"><b>Das hat nicht geklappt.</b> Die Aufgabe ist wieder frei, du kannst sie mit neuer Lage noch einmal übernehmen.</p>
    <p v-else-if="result === 'gone'" class="end-note" role="status"><b>Diese Aufgabe ist vorbei.</b> {{ ended ? 'Der Einsatz ist zu Ende.' : 'Sie wurde schon gelöst oder die Zeit war um.' }}</p>
    <p v-else-if="!left" class="end-note" role="status"><b>Die Zeit ist um.</b> Die Aufgabe ist wieder frei.</p>
    <p v-else-if="missed && (puzzle.kind === 'CORDON' || puzzle.kind === 'TRIAGE')" class="end-note" role="status">{{ puzzle.kind === 'CORDON' ? 'Hier kommt noch jemand durch, der Weg ist markiert.' : 'Mindestens eine Einstufung stimmt noch nicht.' }} Noch {{ puzzle.attemptsLeft }} {{ puzzle.attemptsLeft === 1 ? 'Versuch' : 'Versuche' }}.</p>

    <footer>
      <button v-if="!over && (puzzle.kind === 'CORDON' || puzzle.kind === 'TRIAGE')" class="btn btn-primary" :disabled="busy || !ready" @click="check">Prüfen</button>
      <button class="btn" :class="{ 'btn-primary': over }" :disabled="busy" @click="giveBack">{{ over ? 'Zurück zur Lagetafel' : 'Aufgabe zurückgeben' }}</button>
    </footer>
  </section>
</template>

<style scoped>
.puzzle { display: grid; gap: 12px; max-width: 760px; margin: 0 auto; padding: 16px 16px 130px; }
header { display: flex; align-items: center; justify-content: space-between; }
h3, p { margin: 0; }
h3 { font-size: 24px; }
.clock { padding: 2px 10px; background: var(--surface-3); font: 700 22px/1.3 var(--font-head); font-variant-numeric: tabular-nums; }
.late { background: var(--brand-red); color: #fff; }
.grid { display: grid; grid-template-columns: repeat(var(--n), minmax(0, 1fr)); gap: 3px; width: min(100%, 440px); margin: 0 auto; }
.grid button { aspect-ratio: 1; min-width: 0; padding: 0; border: 0; border-radius: 2px; background: #56565b; color: #fff; font: 700 20px/1 var(--font-head); cursor: pointer; transition: background-color var(--quick); }
.grid button:not(:disabled):hover { background: #717177; }
.grid button:disabled { cursor: default; opacity: 1; }
.grid .house { background: #2a2a2c; }
.grid .danger { background: var(--brand-red); font-size: 28px; }
.grid .near { background: repeating-linear-gradient(45deg, #6b2b2d 0 6px, #56565b 6px 12px); }
.grid .leak { box-shadow: inset 0 0 0 4px var(--fms-3); }
.grid .barrier, .grid .barrier:not(:disabled):hover { background: repeating-linear-gradient(135deg, #fff 0 8px, var(--brand-red) 8px 16px); }
.supply { display: grid; gap: 4px; width: min(100%, 460px); margin: 0 auto; }
.end { font-weight: 600; }
.last { justify-self: end; }
.pipes .grid button { background: var(--surface-3); }
.pipes svg { display: block; width: 100%; height: 100%; transition: transform var(--quick); }
.pipes path { stroke: #8a8984; stroke-width: 9; }
.pipes circle { fill: #8a8984; }
.pipes .wet path { stroke: #f4f1ea; }
.pipes .wet circle { fill: #f4f1ea; }
.search .probed { background: #2f2f32; color: var(--fms-3); }
.search .found { background: var(--fms-1); }
.rules { display: grid; gap: 3px; margin: 0; padding: 10px 12px 10px 32px; background: var(--surface-2); }
.rules i { display: inline-block; width: 11px; height: 11px; margin-right: 4px; background: var(--level); }
.l1, .pick1 { --level: #e03131; }
.l2, .pick2 { --level: #f2c80f; }
.l3, .pick3 { --level: #2f9e44; }
.people { display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
.people li { display: grid; gap: 4px; align-content: start; padding: 10px 12px; border-left: 5px solid var(--level, var(--border)); background: var(--surface-2); }
.people small { color: var(--text-muted); }
.people div { display: flex; gap: 5px; margin-top: 4px; }
.people .btn { flex: 1; box-shadow: inset 0 -3px 0 var(--level); }
.people .on { background: var(--level); color: #fff; }
.people .pick2.on { color: #111; }
.end-note { padding: 9px 12px; border-left: 4px solid var(--brand-red); background: var(--surface-2); }
.good { border-color: var(--fms-1); }
footer { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
