<script setup lang="ts">
import { hasOptions, KINDS } from '@/lib/feedback'
import type { PopupQuestion } from '@/lib/types'

/** Frage an ein Pop-up. Gibt es schon Antworten, bleiben Art und Auswahl, wie sie sind. */
defineProps<{ locked: boolean }>()
const question = defineModel<PopupQuestion>()
const MAX = 10
const toggle = (on: boolean) => (question.value = on ? { text: '', kind: 'STARS', options: ['', ''], comment: true } : undefined)
</script>

<template>
  <fieldset class="ask">
    <label class="check"><input type="checkbox" :checked="!!question" :disabled="locked" @change="toggle(($event.target as HTMLInputElement).checked)" /> <b>Feedback-Frage stellen</b></label>
    <template v-if="question">
      <label class="field">Frage <input v-model="question.text" class="input" maxlength="200" placeholder="Zum Beispiel: Wie gefällt dir das neue Update?" required /></label>
      <p class="label">So antworten die Spieler</p>
      <div class="kinds" role="radiogroup" aria-label="Art der Antwort">
        <label v-for="k in KINDS" :key="k.key" :class="{ on: question.kind === k.key }"><input v-model="question.kind" type="radio" name="kind" :value="k.key" :disabled="locked" /><b>{{ k.name }}</b><small>{{ k.hint }}</small></label>
      </div>
      <template v-if="hasOptions(question.kind)">
        <p class="label">Antworten zur Auswahl</p>
        <div v-for="(_, i) in question.options" :key="i" class="option">
          <input v-model="question.options[i]" class="input" maxlength="80" :placeholder="`Antwort ${i + 1}`" :aria-label="`Antwort ${i + 1}`" :readonly="locked" required />
          <button type="button" class="btn btn-small" :disabled="locked || question.options.length <= 2" :aria-label="`Antwort ${i + 1} entfernen`" @click="question.options.splice(i, 1)">Entfernen</button>
        </div>
        <div class="actions"><button type="button" class="btn btn-small" :disabled="locked || question.options.length >= MAX" @click="question.options.push('')">Antwort hinzufügen</button></div>
      </template>
      <label v-if="question.kind !== 'TEXT'" class="check"><input v-model="question.comment" type="checkbox" /> Spieler dürfen zusätzlich etwas dazu schreiben</label>
      <p v-if="locked" class="muted">Es gibt schon Antworten, deshalb lassen sich Art und Auswahl nicht mehr ändern. Für eine andere Frage lege ein neues Pop-up an.</p>
      <p v-else class="muted">Alle Antworten stehen hier unter „Antworten“ und im Discord-Kanal „feedback“, den nur das Team sieht. Die Spieler lesen, dass ihr Name dabeisteht.</p>
    </template>
  </fieldset>
</template>

<style scoped>
.ask { display: grid; gap: 10px; margin: 0; padding: 12px 14px; border: 1px solid var(--border); border-radius: var(--radius); }
.label { color: var(--text-muted); font-size: 14px; }
.kinds { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 8px; }
.kinds label { display: grid; gap: 2px; padding: 9px 11px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-2); cursor: pointer; }
.kinds label:hover { background: var(--surface-3); }
.kinds .on { border-color: var(--brand-red); box-shadow: inset 3px 0 0 var(--brand-red); }
.kinds input { position: absolute; opacity: 0; pointer-events: none; }
.kinds label:focus-within { outline: 2px solid #fff; outline-offset: 1px; }
.kinds small { color: var(--text-muted); line-height: 1.25; }
.option { display: flex; gap: 8px; }
.option .input { flex: 1; min-width: 0; }
</style>
