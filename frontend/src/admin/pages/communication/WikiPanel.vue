<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import FormatField from '@/components/FormatField.vue'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import AddressBox from '../../components/AddressBox.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { WikiArticle, WikiDraft, WikiHits, WikiState } from '../../types'
import { useUnsaved } from '../../unsaved'

const admin = useAdmin()
const state = ref<WikiState>()
const busy = ref(false)
const options = reactive({ open: true, surprises: true })
const optionsChanged = computed(() => !!state.value && (options.open !== state.value.options.open || options.surprises !== state.value.options.surprises))

async function load() {
  const fresh = await admin.attempt(adminApi.wiki)
  if (!fresh) return
  state.value = fresh
  Object.assign(options, fresh.options)
}
onMounted(load)
async function work<T>(done: string, call: () => Promise<T>): Promise<boolean> {
  busy.value = true
  const ok = await admin.run(done, call)
  busy.value = false
  if (ok) await load()
  return !!ok
}

const edited = ref<{ id?: number }>()
const form = reactive<WikiDraft>({ title: '', text: '', subject: null, visible: true })
const about = ref('')
const original = ref('')
useUnsaved(() => optionsChanged.value || (!!edited.value && JSON.stringify(form) !== original.value))
function edit(article?: WikiArticle, name?: string | null) {
  Object.assign(form, { title: article?.title ?? '', text: article?.text ?? '', subject: article?.subject ?? null, visible: article?.visible ?? true })
  original.value = JSON.stringify(form)
  about.value = name ?? article?.subject ?? ''
  hits.value = undefined
  words.value = ''
  edited.value = { id: article?.id }
}
async function save() {
  const id = edited.value?.id
  if (await work('Text gespeichert', () => (id ? adminApi.saveWikiArticle(id, { ...form }) : adminApi.addWikiArticle({ ...form })))) edited.value = undefined
}

/** Suche nach dem Eintrag, zu dem ein Hinweis gehört. */
const words = ref('')
const hits = ref<WikiHits[]>()
async function find() { if (words.value.trim().length > 1) hits.value = await admin.attempt(() => adminApi.wikiSearch(words.value.trim())) }
const found = computed(() => hits.value?.filter((h) => h.section !== 'anleitungen'))
function choose(entry: { path: string; title: string }) {
  form.subject = entry.path.slice(1)
  about.value = entry.title
  hits.value = undefined
}
</script>

<template>
  <template v-if="state">
    <div class="boxes">
      <AddressBox :site="state.site" :save="adminApi.wikiAddress" :check="adminApi.checkWiki" @saved="load" @checked="state.site = $event" />
      <section class="box">
        <h2>Inhalt</h2>
        <form class="part" @submit.prevent="work('Wiki gespeichert', () => adminApi.wikiOptions({ ...options }))">
          <RightBox right="COMMUNICATION_WIKI">
          <label class="check"><input v-model="options.open" type="checkbox" /> Wiki geöffnet, jeder liest ohne Anmeldung</label>
          <label class="check"><input v-model="options.surprises" type="checkbox" /> Bei Einsätzen zeigen, was nachgefordert werden kann und wozu sie sich ausweiten</label>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !optionsChanged">Speichern</button></div>
          </RightBox>
        </form>
        <p class="muted">Fahrzeuge, Gebäude, Ausrüstung, Lehrgänge und Einsätze liest das Wiki selbst aus dem Spiel. Was du unter „Inhalte“ oder bei den Preisen änderst, steht spätestens nach einer Minute dort.</p>
      </section>
    </div>

    <div class="page-head"><h2 class="head">Texte des Teams</h2><button v-if="admin.can('COMMUNICATION_WIKI')" class="btn btn-primary" @click="edit()">Neuer Text</button></div>
    <div v-if="state.articles.length" class="scroll">
      <table class="table">
        <thead><tr><th>Titel</th><th>Steht bei</th><th>Geändert</th><th /></tr></thead>
        <tbody>
          <tr v-for="{ article: a, about: name } in state.articles" :key="a.id">
            <td>{{ a.title }} <span v-if="!a.visible" class="tag">verborgen</span></td>
            <td>{{ a.subject ? (name ?? `${a.subject} (gibt es nicht mehr)`) : 'Anleitungen' }}</td>
            <td>{{ formatStamp(a.updatedAt) }}<small v-if="a.updatedBy" class="muted">{{ a.updatedBy }}</small></td>
            <td class="tools">
              <button class="btn btn-small" @click="edit(a, name)">{{ admin.can('COMMUNICATION_WIKI') ? 'Bearbeiten' : 'Ansehen' }}</button>
              <ConfirmButton v-if="admin.can('COMMUNICATION_WIKI')" small title="Text löschen" :text="`„${a.title}“ verschwindet aus dem Wiki.`" :disabled="busy" @confirm="work('Text gelöscht', () => adminApi.deleteWikiArticle(a.id))">Löschen</ConfirmButton>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-else icon="rules" title="Noch keine eigenen Texte">Schreib eine Anleitung oder einen Hinweis zu einem Fahrzeug, Gebäude oder Einsatz.</EmptyNote>

    <BaseDialog v-if="edited" wide :title="edited.id ? 'Text bearbeiten' : 'Neuer Text'" :may-close="admin.mayLeave" @close="edited = undefined">
      <form class="form" @submit.prevent="save">
        <RightBox right="COMMUNICATION_WIKI">
        <label class="field">Titel <input v-model="form.title" class="input" maxlength="100" required /></label>
        <div class="field">
          <span>Steht bei: <b>{{ form.subject ? about : 'Anleitungen' }}</b> <button v-if="form.subject" type="button" class="link" @click="form.subject = null">Als eigene Anleitung</button></span>
          <div class="find"><input v-model="words" class="input" maxlength="100" placeholder="Eintrag suchen, zu dem der Hinweis gehört" aria-label="Eintrag suchen" @keydown.enter.prevent="find" /><button type="button" class="btn" @click="find">Suchen</button></div>
          <ul v-if="found" class="found">
            <template v-for="h in found" :key="h.section"><li v-for="e in h.entries" :key="e.path"><button type="button" class="link" @click="choose(e)">{{ e.title }}</button> <span class="muted">{{ h.title }}{{ e.name && `, ${e.name}` }}</span></li></template>
            <li v-if="!found.length" class="muted">Nichts gefunden.</li>
          </ul>
        </div>
        <FormatField v-model="form.text" label="Text" :rows="12" :maxlength="20000" />
        <label class="check"><input v-model="form.visible" type="checkbox" /> Für alle sichtbar</label>
        <div class="actions"><button class="btn btn-primary" :disabled="busy || !form.title.trim() || !form.text.trim()">Speichern</button></div>
        </RightBox>
      </form>
    </BaseDialog>
  </template>
</template>

<style scoped>
.part { display: grid; gap: 10px; }
.head { margin-right: auto; }
td small { display: block; }
.tools { white-space: nowrap; }
.tools > * + * { margin-left: 6px; }
.find { display: flex; gap: 6px; margin-top: 6px; }
.find .input { flex: 1; min-width: 0; }
.found { max-height: 200px; margin: 6px 0 0; padding: 0; overflow: auto; list-style: none; }
.found li { padding: 3px 0; }
</style>
