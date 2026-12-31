<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { adminApi } from '../../api'
import SaveBar from '../../components/SaveBar.vue'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import type { ApplicationForm } from '../../types'
import { useUnsaved } from '../../unsaved'

/** Posten, Fragen und Regeln der Bewerbung. */
const props = defineProps<{ form: ApplicationForm }>()
const emit = defineEmits<{ saved: [] }>()
const MAX_POSTS = 20
const MAX_QUESTIONS = 15
const admin = useAdmin()
const copy = (form: ApplicationForm) => JSON.parse(JSON.stringify(form)) as ApplicationForm
const draft = ref(copy(props.form))
const busy = ref(false)
const changed = computed(() => JSON.stringify(draft.value) !== JSON.stringify(props.form))
const problem = computed(() => (!draft.value.questions.length ? 'Stelle mindestens eine Frage' : draft.value.open && !draft.value.posts.some((p) => p.open) ? 'Markiere mindestens einen Posten als gesucht oder schalte Bewerbungen ab' : ''))
useUnsaved(() => changed.value)
watch(() => props.form, (now) => { draft.value = copy(now) })

const key = () => crypto.getRandomValues(new Uint32Array(2)).reduce((text, n) => text + n.toString(36), 'x')
function move<T>(list: T[], index: number, by: number) {
  list.splice(index + by, 0, ...list.splice(index, 1))
}
async function save() {
  busy.value = true
  if (await admin.run('Formular gespeichert', () => adminApi.saveApplicationForm(draft.value))) emit('saved')
  busy.value = false
}
</script>

<template>
  <form class="settings" @submit.prevent="save">
    <RightBox right="APPLICATIONS_FORM">
    <section class="box">
      <h2>Allgemein</h2>
      <label class="check"><input v-model="draft.open" type="checkbox" /> Spieler können sich bewerben</label>
      <label class="field">Text über dem Formular <textarea v-model="draft.intro" class="input" rows="4" maxlength="2000" /></label>
      <div class="fields">
        <label class="field">Mindestalter in Jahren (0 = keins) <input v-model.number="draft.minAge" class="input" type="number" min="0" max="99" required /></label>
        <label class="field">Tage bis zur nächsten Bewerbung nach einer Entscheidung <input v-model.number="draft.waitDays" class="input" type="number" min="0" max="180" required /></label>
      </div>
      <p class="muted">Das Mindestalter bestätigen Spieler mit einem Haken. Das Alter selbst speichert das Spiel nicht.</p>
    </section>
    <section class="box">
      <h2>Posten</h2>
      <p class="muted">Spieler sehen nur, was gerade gesucht ist. Schon eingegangene Bewerbungen ändern sich nicht mit.</p>
      <div v-for="(p, i) in draft.posts" :key="p.key" class="entry">
        <label class="field">Name <input v-model="p.name" class="input" maxlength="60" required /></label>
        <label class="field">Aufgaben <textarea v-model="p.text" class="input" rows="2" maxlength="500" /></label>
        <div class="actions">
          <label class="check"><input v-model="p.open" type="checkbox" /> gesucht</label>
          <button type="button" class="btn btn-small" :disabled="!i" :aria-label="`${p.name} nach oben`" @click="move(draft.posts, i, -1)">↑</button>
          <button type="button" class="btn btn-small" :disabled="i === draft.posts.length - 1" :aria-label="`${p.name} nach unten`" @click="move(draft.posts, i, 1)">↓</button>
          <button type="button" class="btn btn-small" @click="draft.posts.splice(i, 1)">Entfernen</button>
        </div>
      </div>
      <div class="actions"><button type="button" class="btn" :disabled="draft.posts.length >= MAX_POSTS" @click="draft.posts.push({ key: key(), name: '', text: '', open: true })">Posten hinzufügen</button></div>
    </section>
    <section class="box">
      <h2>Fragen</h2>
      <div v-for="(q, i) in draft.questions" :key="q.key" class="entry">
        <label class="field">Frage <input v-model="q.text" class="input" maxlength="200" required /></label>
        <label class="field">Hinweis darunter (freiwillig) <input v-model="q.hint" class="input" maxlength="300" /></label>
        <div class="actions">
          <label class="check"><input v-model="q.required" type="checkbox" /> Pflicht</label>
          <button type="button" class="btn btn-small" :disabled="!i" :aria-label="`Frage ${i + 1} nach oben`" @click="move(draft.questions, i, -1)">↑</button>
          <button type="button" class="btn btn-small" :disabled="i === draft.questions.length - 1" :aria-label="`Frage ${i + 1} nach unten`" @click="move(draft.questions, i, 1)">↓</button>
          <button type="button" class="btn btn-small" @click="draft.questions.splice(i, 1)">Entfernen</button>
        </div>
      </div>
      <div class="actions"><button type="button" class="btn" :disabled="draft.questions.length >= MAX_QUESTIONS" @click="draft.questions.push({ key: key(), text: '', hint: '', required: true })">Frage hinzufügen</button></div>
      <p class="muted">Frag nur, was ihr für die Entscheidung braucht. Nach Gesundheit, Religion, Adresse oder Geburtsdatum solltet ihr nicht fragen.</p>
    </section>
    <SaveBar :changed="changed" :busy="busy" :problem="problem" @discard="draft = copy(form)" />
    </RightBox>
  </form>
</template>

<style scoped>
.settings { display: grid; gap: 14px; }
.entry { display: grid; gap: 8px; padding: 10px 0 12px; border-bottom: 1px solid var(--line); }
textarea { font: inherit; resize: vertical; }
</style>
