<script setup lang="ts">
import { FACES } from '@/lib/feedback'
import type { PopupAnswer, PopupQuestion } from '@/lib/types'

/** Frage an einem Pop-up. Je nach Art Sterne, Gesichter, Zahlen, Knöpfe oder ein Textfeld. */
const { question } = defineProps<{ question: PopupQuestion }>()
const answer = defineModel<PopupAnswer>({ required: true })
const rate = (rating: number) => (answer.value = { ...answer.value, rating })
function pick(index: number) {
  const now = answer.value.picks
  const picks = question.kind === 'CHOICE' ? [index] : now.includes(index) ? now.filter((i) => i !== index) : [...now, index]
  answer.value = { ...answer.value, picks }
}
</script>

<template>
  <section class="question">
    <h3>{{ question.text }}</h3>
    <div v-if="question.kind === 'STARS'" class="stars" role="radiogroup" :aria-label="question.text">
      <button v-for="n in 5" :key="n" type="button" role="radio" :class="{ on: n <= (answer.rating ?? 0) }" :aria-checked="answer.rating === n" :aria-label="n === 1 ? '1 Stern' : `${n} Sterne`" @click="rate(n)">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m12 2.5 2.9 6.2 6.8.8-5 4.7 1.3 6.7-6-3.3-6 3.3 1.3-6.7-5-4.7 6.8-.8z" /></svg>
      </button>
    </div>
    <div v-else-if="question.kind === 'FACES'" class="faces" role="radiogroup" :aria-label="question.text">
      <button v-for="(f, i) in FACES" :key="f.name" type="button" role="radio" :aria-checked="answer.rating === i + 1" @click="rate(i + 1)"><span aria-hidden="true">{{ f.sign }}</span>{{ f.name }}</button>
    </div>
    <template v-else-if="question.kind === 'SCALE'">
      <div class="scale" role="radiogroup" :aria-label="question.text"><button v-for="n in 11" :key="n" type="button" role="radio" :aria-checked="answer.rating === n - 1" @click="rate(n - 1)">{{ n - 1 }}</button></div>
      <p class="ends"><span>gar nicht</span><span>voll und ganz</span></p>
    </template>
    <div v-else-if="question.kind === 'YES_NO'" class="picks two" role="radiogroup" :aria-label="question.text">
      <button type="button" role="radio" :aria-checked="answer.rating === 1" @click="rate(1)">Ja</button><button type="button" role="radio" :aria-checked="answer.rating === 0" @click="rate(0)">Nein</button>
    </div>
    <template v-else-if="question.kind !== 'TEXT'">
      <p v-if="question.kind === 'MULTI'" class="muted">Mehrere Antworten möglich</p>
      <div class="picks" :role="question.kind === 'CHOICE' ? 'radiogroup' : 'group'" :aria-label="question.text">
        <button v-for="(option, i) in question.options" :key="i" type="button" :role="question.kind === 'CHOICE' ? 'radio' : 'checkbox'" :aria-checked="answer.picks.includes(i)" @click="pick(i)">{{ option }}</button>
      </div>
    </template>
    <label v-if="question.kind === 'TEXT' || question.comment" class="field">{{ question.kind === 'TEXT' ? 'Deine Antwort' : 'Möchtest du etwas dazu sagen? (freiwillig)' }}
      <textarea class="input" rows="3" maxlength="1000" :value="answer.text" @input="answer = { ...answer, text: ($event.target as HTMLTextAreaElement).value }" />
    </label>
    <p class="muted small">Das Team sieht deine Antwort zusammen mit deinem Namen.</p>
  </section>
</template>

<style scoped>
.question { display: grid; gap: 12px; margin: 0 20px 18px; padding: 16px; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius-large); }
h3 { font-size: 19px; line-height: 1.25; overflow-wrap: anywhere; }
button { border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-3); color: var(--text); cursor: pointer; transition: background-color var(--quick), border-color var(--quick); }
button:hover { background: var(--hover); }
[aria-checked='true'] { border-color: var(--brand-red); background: var(--brand-red) !important; color: #fff; font-weight: 600; }
.stars { display: flex; gap: 4px; }
.stars button { padding: 4px; background: none !important; border: 0; }
.stars svg { display: block; width: 44px; height: 44px; fill: none; stroke: var(--text-muted); stroke-width: 1.5; stroke-linejoin: round; transition: transform var(--quick); }
.stars button:hover svg { transform: scale(1.1); }
.stars .on svg { fill: #f5b301; stroke: #f5b301; }
.faces { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 6px; }
.faces button { display: grid; justify-items: center; gap: 2px; padding: 8px 2px; font-size: 12px; line-height: 1.2; }
.faces span { font-size: 30px; line-height: 1.2; }
.scale { display: grid; grid-template-columns: repeat(11, minmax(0, 1fr)); gap: 4px; }
.scale button { min-height: 44px; padding: 0; font-variant-numeric: tabular-nums; }
.ends { display: flex; justify-content: space-between; margin-top: -8px; color: var(--text-muted); font-size: 13px; }
.picks { display: grid; gap: 6px; }
.picks button { min-height: 44px; padding: 8px 14px; text-align: left; overflow-wrap: anywhere; }
.two { grid-template-columns: 1fr 1fr; }
.two button { text-align: center; }
.small { font-size: 13px; }
@media (max-width: 520px) { .scale { grid-template-columns: repeat(6, minmax(0, 1fr)); } .question { margin-inline: 12px; padding: 12px; } .stars svg { width: 40px; height: 40px; } }
</style>
