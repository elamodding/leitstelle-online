<script setup lang="ts">
import { computed, ref } from 'vue'
import { useBoard } from '@/board'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { dayKey, localInput, monthDays } from '@/lib/calendar'
import { formatClock, formatDateTime, formatSpan } from '@/lib/format'
import type { AllianceBoard, AllianceDate, DateAnswer } from '@/lib/types'

/** Termine des Verbunds als Monatsblatt und Liste. */
const game = useGame()
const board = useBoard()
const busy = ref(false)
const month = ref(new Date(new Date().getFullYear(), new Date().getMonth(), 1))
const chosen = ref<string>()
const creating = ref(false)
const title = ref('')
const text = ref('')
const start = ref('')
const minutes = ref(60)

const byDay = computed(() => {
  const days = new Map<string, AllianceDate[]>()
  for (const date of board.view?.dates ?? []) {
    const key = dayKey(new Date(date.startsAt))
    days.set(key, [...(days.get(key) ?? []), date])
  }
  return days
})
const days = computed(() => monthDays(month.value.getFullYear(), month.value.getMonth()))
const today = computed(() => dayKey(new Date(game.now)))
const heading = computed(() => month.value.toLocaleDateString('de-DE', { month: 'long', year: 'numeric' }))
const move = (by: number) => (month.value = new Date(month.value.getFullYear(), month.value.getMonth() + by, 1))
/** Ohne gewählten Tag alles, was noch kommt oder läuft. */
const list = computed(() => (chosen.value ? byDay.value.get(chosen.value) ?? [] : (board.view?.dates ?? []).filter((d) => Date.parse(d.endsAt) > game.now)))
const ANSWERS: { key: DateAnswer; label: string; list: 'yes' | 'maybe' | 'no' }[] = [
  { key: 'YES', label: 'Dabei', list: 'yes' }, { key: 'MAYBE', label: 'Vielleicht', list: 'maybe' }, { key: 'NO', label: 'Nicht dabei', list: 'no' }]
const LENGTHS = [15, 30, 60, 90, 120, 180, 240, 480, 720, 1440, 2880, 10080]

function choose(day: Date) {
  const key = dayKey(day)
  chosen.value = chosen.value === key ? undefined : key
}
function begin() {
  const day = chosen.value && chosen.value >= today.value ? new Date(`${chosen.value}T20:00`) : new Date(game.now + 86_400_000)
  if (!chosen.value) day.setHours(20, 0)
  start.value = localInput(day)
  creating.value = true
}
async function send(action: () => Promise<AllianceBoard>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  if (result) board.show(result)
  return !!result
}
async function create() {
  if (!await send(() => api.addDate({ title: title.value.trim(), text: text.value.trim(), startsAt: new Date(start.value).toISOString(), minutes: minutes.value }))) return
  title.value = text.value = ''
  creating.value = false
}
function remove(date: AllianceDate) {
  if (confirm(`Termin „${date.title}“ löschen?`)) void send(() => api.removeDate(date.id))
}
</script>

<template>
  <div class="pane">
    <p v-if="!board.view" class="empty">{{ board.failed ? 'Der Kalender ist gerade nicht erreichbar.' : 'Wird geladen.' }}</p>
    <template v-else>
      <div class="row">
        <button class="btn btn-small" aria-label="Vorheriger Monat" @click="move(-1)">‹</button>
        <h3 aria-live="polite">{{ heading }}</h3>
        <button class="btn btn-small" aria-label="Nächster Monat" @click="move(1)">›</button>
        <button v-if="game.can('BOARD') && !creating" class="btn btn-primary btn-small push" @click="begin">Neuer Termin</button>
      </div>
      <form v-if="creating" class="card" @submit.prevent="create">
        <label class="field">Titel <input v-model="title" class="input" required maxlength="100" placeholder="Zum Beispiel: Gemeinsame Großlage" /></label>
        <div class="two">
          <label class="field">Beginn <input v-model="start" class="input" type="datetime-local" required /></label>
          <label class="field">Dauer <select v-model.number="minutes" class="input"><option v-for="m in LENGTHS" :key="m" :value="m">{{ formatSpan(m * 60) }}</option></select></label>
        </div>
        <label class="field">Beschreibung <textarea v-model="text" class="input" rows="3" maxlength="1000" /></label>
        <p class="muted">Alle Mitglieder können zusagen, auch auf Discord. Wer dabei ist oder vielleicht kommt, bekommt 30 Minuten vorher eine Nachricht ins Postfach.</p>
        <div class="row"><button class="btn btn-primary" :disabled="busy || !title.trim() || !start">Termin eintragen</button><button type="button" class="btn" @click="creating = false">Abbrechen</button></div>
      </form>
      <div class="sheet">
        <b v-for="d in ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So']" :key="d">{{ d }}</b>
        <button
          v-for="day in days" :key="dayKey(day)" :class="{ other: day.getMonth() !== month.getMonth(), today: dayKey(day) === today }" :aria-pressed="chosen === dayKey(day)"
          :aria-label="`${day.toLocaleDateString('de-DE', { day: 'numeric', month: 'long' })}, ${byDay.get(dayKey(day))?.length ?? 0} Termine`" @click="choose(day)"
        >
          <span>{{ day.getDate() }}</span>
          <small v-for="date in (byDay.get(dayKey(day)) ?? []).slice(0, 2)" :key="date.id">{{ formatClock(date.startsAt) }} {{ date.title }}</small>
          <small v-if="(byDay.get(dayKey(day))?.length ?? 0) > 2">und {{ byDay.get(dayKey(day))!.length - 2 }} mehr</small>
        </button>
      </div>
      <div class="row"><h3>{{ chosen ? new Date(`${chosen}T12:00`).toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' }) : 'Kommende Termine' }}</h3><button v-if="chosen" class="btn btn-small" @click="chosen = undefined">Alle kommenden zeigen</button></div>
      <article v-for="date in list" :key="date.id" class="card">
        <div class="row"><strong>{{ date.title }}</strong><span class="muted push">{{ formatDateTime(date.startsAt) }}, {{ formatSpan(date.minutes * 60) }}</span></div>
        <p v-if="date.text" class="multiline">{{ date.text }}</p>
        <div v-if="Date.parse(date.endsAt) > game.now" class="row">
          <button v-for="a in ANSWERS" :key="a.key" class="btn btn-small" :class="{ on: date.mine === a.key }" :aria-pressed="date.mine === a.key" :disabled="busy" @click="send(() => api.answerDate(date.id, a.key))">{{ a.label }}</button>
          <button v-if="game.can('BOARD')" class="btn btn-small push" :disabled="busy" @click="remove(date)">Löschen</button>
        </div>
        <p v-for="a in ANSWERS.filter((x) => date[x.list].length)" :key="a.key"><b>{{ a.label }} ({{ date[a.list].length }}):</b> {{ date[a.list].join(', ') }}</p>
        <p v-if="date.author" class="muted">Eingetragen von {{ date.author }}</p>
      </article>
      <p v-if="!list.length" class="empty">{{ chosen ? 'An diesem Tag ist nichts geplant.' : 'Keine Termine geplant.' }}</p>
    </template>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
.two { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; }
.on, .on:hover { background: var(--brand-red); border-color: var(--brand-red); color: #fff; }
.sheet { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); gap: 3px; }
.sheet b { color: var(--text-muted); font-size: 12px; text-align: center; }
.sheet button { display: grid; align-content: start; gap: 2px; min-height: 68px; padding: 5px 6px; background: var(--surface-2); border: 1px solid transparent; border-radius: var(--radius); color: var(--text); text-align: left; }
.sheet button:hover { background: var(--surface-3); }
.sheet .other { opacity: 0.45; }
.sheet .today span { justify-self: start; padding: 0 6px; background: var(--brand-red); border-radius: var(--radius); color: #fff; }
.sheet [aria-pressed='true'] { border-color: #fff; }
small { overflow: hidden; padding: 0 4px; background: var(--surface-3); border-radius: 2px; font-size: 11px; line-height: 16px; text-overflow: ellipsis; white-space: nowrap; }
@media (max-width: 700px) { .sheet button { min-height: 46px; } small { height: 5px; padding: 0; background: var(--brand-red); font-size: 0; } }
</style>
