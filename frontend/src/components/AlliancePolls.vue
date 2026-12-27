<script setup lang="ts">
import { computed, ref } from 'vue'
import { useBoard } from '@/board'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatSpan } from '@/lib/format'
import type { AllianceBoard, AlliancePoll } from '@/lib/types'

/** Umfragen im Verbund. */
const MAX_OPTIONS = 10
const LENGTHS = [1, 6, 12, 24, 48, 72, 168, 336, 720]
const game = useGame()
const board = useBoard()
const busy = ref(false)
const creating = ref(false)
const question = ref('')
const options = ref(['', ''])
const multiple = ref(false)
const hours = ref(48)
const filled = computed(() => [...new Set(options.value.map((o) => o.trim()).filter(Boolean))])
const running = (poll: AlliancePoll) => poll.open && Date.parse(poll.endsAt) > game.now
const share = (poll: AlliancePoll, votes: number) => (poll.voters ? Math.round((votes / poll.voters) * 100) : 0)

async function send(action: () => Promise<AllianceBoard>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  if (result) board.show(result)
  return !!result
}
function vote(poll: AlliancePoll, index: number) {
  const mine = poll.options.flatMap((o, i) => (o.mine ? [i] : []))
  const next = mine.includes(index) ? mine.filter((i) => i !== index) : poll.multiple ? [...mine, index] : [index]
  void send(() => api.votePoll(poll.id, next))
}
async function create() {
  if (!await send(() => api.addPoll({ question: question.value.trim(), options: filled.value, multiple: multiple.value, hours: hours.value }))) return
  question.value = ''
  options.value = ['', '']
  creating.value = false
}
function remove(poll: AlliancePoll) {
  if (confirm('Diese Umfrage mit allen Stimmen löschen?')) void send(() => api.removePoll(poll.id))
}
</script>

<template>
  <div class="pane">
    <p v-if="!board.view" class="empty">{{ board.failed ? 'Die Umfragen sind gerade nicht erreichbar.' : 'Wird geladen.' }}</p>
    <template v-else>
      <div class="row"><h3>Umfragen</h3><button v-if="game.can('BOARD') && !creating" class="btn btn-primary btn-small push" @click="creating = true">Neue Umfrage</button></div>
      <form v-if="creating" class="card" @submit.prevent="create">
        <label class="field">Frage <input v-model="question" class="input" required maxlength="200" placeholder="Zum Beispiel: Wann starten wir die nächste Großlage?" /></label>
        <label v-for="(_, i) in options" :key="i" class="field">Antwort {{ i + 1 }} <input v-model="options[i]" class="input" maxlength="75" /></label>
        <div class="row">
          <button type="button" class="btn btn-small" :disabled="options.length >= MAX_OPTIONS" @click="options.push('')">Weitere Antwort</button>
          <label class="row"><input v-model="multiple" type="checkbox" /> Mehrere Antworten erlauben</label>
        </div>
        <label class="field">Läuft <select v-model.number="hours" class="input"><option v-for="h in LENGTHS" :key="h" :value="h">{{ formatSpan(h * 3600) }}</option></select></label>
        <div class="row"><button class="btn btn-primary" :disabled="busy || !question.trim() || filled.length < 2">Umfrage starten</button><button type="button" class="btn" @click="creating = false">Abbrechen</button></div>
      </form>
      <article v-for="poll in board.view.polls" :key="poll.id" class="card">
        <strong>{{ poll.question }}</strong>
        <button v-for="(option, i) in poll.options" :key="i" class="option" :class="{ mine: option.mine }" :aria-pressed="option.mine" :disabled="busy || !running(poll)" @click="vote(poll, i)">
          <i :style="{ width: `${share(poll, option.votes)}%` }" /><span>{{ option.mine ? '✓ ' : '' }}{{ option.text }}</span><span>{{ share(poll, option.votes) }} % ({{ option.votes }})</span>
        </button>
        <div class="row">
          <span class="muted">{{ poll.voters === 1 ? 'Ein Mitglied hat' : `${poll.voters} Mitglieder haben` }} abgestimmt. {{ running(poll) ? `Läuft bis ${formatDateTime(poll.endsAt)}${poll.multiple ? ', mehrere Antworten möglich' : ''}.` : 'Beendet.' }}{{ poll.author ? ` Von ${poll.author}.` : '' }}</span>
          <template v-if="game.can('BOARD')">
            <button v-if="running(poll)" class="btn btn-small push" :disabled="busy" @click="send(() => api.endPoll(poll.id))">Beenden</button>
            <button class="btn btn-small" :class="{ push: !running(poll) }" :disabled="busy" @click="remove(poll)">Löschen</button>
          </template>
        </div>
      </article>
      <p v-if="!board.view.polls.length" class="empty">Zurzeit gibt es keine Umfrage.</p>
    </template>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
strong { color: #fff; font-size: 17px; }
.option { position: relative; display: flex; justify-content: space-between; gap: 12px; min-height: 38px; padding: 8px 12px; overflow: hidden; background: var(--surface-3); border: 1px solid transparent; border-radius: var(--radius); color: var(--text); text-align: left; }
.option:hover:not(:disabled) { border-color: var(--border); }
.option:disabled { opacity: 1; cursor: default; }
.option i { position: absolute; inset: 0 auto 0 0; background: var(--border); transition: width var(--calm) var(--ease); }
.option span { position: relative; overflow-wrap: anywhere; }
.option span:last-child { flex: none; font-variant-numeric: tabular-nums; }
.mine { border-color: var(--brand-red); color: #fff; }
</style>
