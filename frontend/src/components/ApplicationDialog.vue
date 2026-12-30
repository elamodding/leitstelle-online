<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { APPLICATION_STATE, missing, undecided } from '@/lib/application'
import { formatDate } from '@/lib/format'
import type { ApplicationView } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Bewerbung für das Team: Posten wählen, Fragen beantworten und den Stand verfolgen. */
const emit = defineEmits<{ close: [] }>()
const MAX = 2000
const game = useGame()
const view = ref<ApplicationView>()
const post = ref('')
const answers = reactive<Record<string, string>>({})
const oldEnough = ref(false)
const busy = ref(false)
const asking = ref<number>()
/** Nach dem Absenden ist nichts mehr zu verlieren. */
const written = computed(() => !view.value?.blocked && Object.values(answers).some((a) => a.trim()))
const gap = computed(() => (view.value ? missing(view.value, post.value, answers, oldEnough.value) : ''))

const load = async () => { view.value = await game.attempt(api.applications) ?? view.value }
onMounted(load)
watch(() => game.applicationVersion, load)

async function send() {
  busy.value = true
  const next = await game.attempt(() => api.apply(post.value, { ...answers }, oldEnough.value))
  busy.value = false
  // Vielleicht hat das Team das Formular inzwischen geändert. Die Antworten bleiben stehen.
  if (!next) return load()
  view.value = next
  Object.keys(answers).forEach((key) => delete answers[key])
  game.toast('Danke! Deine Bewerbung ist beim Team', 'success')
}
async function withdraw(id: number) {
  busy.value = true
  const next = await game.attempt(() => api.withdrawApplication(id))
  busy.value = false
  asking.value = undefined
  if (next) {
    view.value = next
    game.toast('Bewerbung zurückgezogen und gelöscht', 'success')
  } else await load()
}
const mayClose = () => !written.value || confirm('Deine Antworten sind noch nicht abgeschickt. Trotzdem schließen?')
</script>

<template>
  <BaseDialog title="Bewirb dich fürs Team" :may-close="mayClose" @close="emit('close')">
    <div v-if="view" class="body">
      <article v-for="a in view.own" :key="a.id" class="own">
        <header><h3>{{ a.post }}</h3><span class="state" :class="a.state">{{ APPLICATION_STATE[a.state] }}</span></header>
        <p class="muted">Abgeschickt am {{ formatDate(a.createdAt) }}<template v-if="a.decidedAt">, entschieden am {{ formatDate(a.decidedAt) }}</template></p>
        <p v-if="a.reply" class="answer">{{ a.reply }}</p>
        <details>
          <summary>Deine Antworten</summary>
          <dl><template v-for="(x, i) in a.answers" :key="i"><dt>{{ x.question }}</dt><dd>{{ x.answer }}</dd></template></dl>
        </details>
        <template v-if="undecided(a.state)">
          <div v-if="asking === a.id" class="row">
            <span>Wirklich zurückziehen? Deine Antworten werden gelöscht.</span>
            <button class="btn btn-small btn-primary" :disabled="busy" @click="withdraw(a.id)">Ja, zurückziehen</button>
            <button class="btn btn-small" @click="asking = undefined">Nein</button>
          </div>
          <div v-else class="row"><button class="btn btn-small" @click="asking = a.id">Bewerbung zurückziehen</button></div>
        </template>
      </article>
      <p v-if="view.blocked" class="note">{{ view.blocked }}</p>
      <form v-else id="application" class="form" @submit.prevent="send">
        <p v-if="view.intro" class="intro">{{ view.intro }}</p>
        <fieldset>
          <legend>Wofür möchtest du dich bewerben?</legend>
          <div class="posts">
            <label v-for="p in view.posts" :key="p.key" :class="{ on: post === p.key }"><input v-model="post" type="radio" name="post" :value="p.key" /><b>{{ p.name }}</b><small>{{ p.text }}</small></label>
          </div>
        </fieldset>
        <label v-for="q in view.questions" :key="q.key" class="question">
          <span>{{ q.text }} <small v-if="!q.required">(freiwillig)</small></span>
          <small v-if="q.hint" class="hint">{{ q.hint }}</small>
          <textarea v-model="answers[q.key]" class="input" rows="3" :maxlength="MAX" :required="q.required" />
        </label>
        <label v-if="view.minAge" class="check"><input v-model="oldEnough" type="checkbox" /> Ich bin mindestens {{ view.minAge }} Jahre alt.</label>
        <p class="hint">Lesen können deine Bewerbung nur Teammitglieder, die darüber entscheiden. Du kannst sie bis zur Entscheidung zurückziehen. {{ view.keepDays }} Tage nach der Entscheidung löscht das Spiel sie, ohne Entscheidung ebenso lange nach dem Absenden.</p>
      </form>
    </div>
    <template v-if="view && !view.blocked" #footer><span class="gap" role="status">{{ gap }}</span><button class="btn btn-primary" form="application" :disabled="busy || !!gap">Bewerbung abschicken</button></template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 14px; padding: 16px; }
.form { display: grid; gap: 16px; }
.intro, .answer { white-space: pre-line; overflow-wrap: anywhere; }
fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
legend, .question > span { padding: 0; color: #fff; font-weight: 600; }
legend { margin-bottom: 8px; }
.posts { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(260px, 100%), 1fr)); gap: 8px; }
.posts label { position: relative; display: grid; gap: 3px; align-content: start; padding: 10px 12px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-2); cursor: pointer; }
.posts label:hover { background: var(--surface-3); }
.posts .on { border-color: var(--brand-red); box-shadow: inset 3px 0 0 var(--brand-red); }
.posts input { position: absolute; opacity: 0; pointer-events: none; }
.posts label:focus-within { outline: 2px solid #fff; outline-offset: 1px; }
.posts small { color: var(--text-muted); font-size: 13px; line-height: 1.35; }
.question { display: grid; gap: 5px; }
.question small { font-weight: 400; }
.hint, .question small { color: var(--text-muted); font-size: 13px; }
textarea { font: inherit; resize: vertical; }
.check { display: flex; align-items: center; gap: 8px; }
.own { display: grid; gap: 8px; padding: 12px 14px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-2); }
.own header, .row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.state { padding: 1px 8px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-3); font-size: 13px; }
.ACCEPTED { background: #17351e; border-color: #2b8a3e; color: #fff; }
.answer { padding-left: 10px; border-left: 3px solid var(--border); }
summary { cursor: pointer; }
dl { margin: 8px 0 0; }
dt { color: var(--text-muted); font-size: 13px; }
dd { margin: 0 0 10px; white-space: pre-line; overflow-wrap: anywhere; }
.note { padding: 10px 12px; border-left: 3px solid var(--brand-red); background: var(--surface-2); }
.gap { margin-right: auto; color: var(--text-muted); }
</style>
