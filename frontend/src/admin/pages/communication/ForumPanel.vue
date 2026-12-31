<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import AddressBox from '../../components/AddressBox.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import type { ForumBoardAdmin, ForumBody, ForumDraft, ForumState } from '../../types'
import { useUnsaved } from '../../unsaved'

const admin = useAdmin()
const state = ref<ForumState>()
const busy = ref(false)

const options = reactive({ open: true, guests: true, discord: true, discordNames: true })
const optionsChanged = computed(() => !!state.value && JSON.stringify(options) !== JSON.stringify(pick(state.value.options)))
const pick = (o: ForumState['options']) => ({ open: o.open, guests: o.guests, discord: o.discord, discordNames: o.discordNames })

function take(fresh?: ForumState) {
  if (!fresh) return
  state.value = fresh
  Object.assign(options, pick(fresh.options))
}
const load = async () => take(await admin.attempt(adminApi.forum))
onMounted(load)

async function work<T>(done: string, call: () => Promise<T>): Promise<boolean> {
  busy.value = true
  const ok = await admin.run(done, call)
  busy.value = false
  if (ok) await load()
  return !!ok
}
const saveOptions = () => work('Forum gespeichert', () => adminApi.forumOptions({ ...options }))
const edited = ref<{ id?: number }>()
const form = reactive<ForumDraft>({ name: '', description: '', teamOnly: false, synced: true, channel: '', tags: [], tagRequired: false })
const original = ref('')
useUnsaved(() => optionsChanged.value || (!!edited.value && JSON.stringify(form) !== original.value))
function edit(board?: ForumBoardAdmin) {
  Object.assign(form, { name: board?.name ?? '', description: board?.description ?? '', teamOnly: board?.teamOnly ?? false, synced: board?.synced ?? true, channel: board?.channel ?? '',
    tags: board?.tags.map((t) => ({ ...t })) ?? [], tagRequired: board?.tagRequired ?? false })
  original.value = JSON.stringify(form)
  edited.value = { id: board?.id }
}
const TAGS = 20
function moveTag(index: number, by: number) {
  form.tags.splice(index + by, 0, ...form.tags.splice(index, 1))
}
function changes(): ForumBody {
  const { tags, tagRequired, ...rest } = form
  const old = JSON.parse(original.value) as ForumDraft
  return { ...rest, ...(JSON.stringify(tags) === JSON.stringify(old.tags) ? {} : { tags, tagsBefore: old.tags }), ...(tagRequired === old.tagRequired ? {} : { tagRequired }) }
}
async function saveBoard() {
  const id = edited.value?.id
  if (await work('Bereich gespeichert', () => (id ? adminApi.saveForumBoard(id, changes()) : adminApi.addForumBoard({ ...form })))) edited.value = undefined
}
function move(index: number, by: number) {
  const ids = state.value!.boards.map((b) => b.id)
  ids.splice(index + by, 0, ...ids.splice(index, 1))
  void work('Reihenfolge gespeichert', () => adminApi.orderForum(ids))
}
const doomed = ref<ForumBoardAdmin>()
const into = ref<number | ''>('')
async function remove() {
  const board = doomed.value!
  if (await work('Bereich gelöscht', () => adminApi.deleteForumBoard(board.id, into.value || undefined, board.topics))) doomed.value = undefined
}
/** Kanäle, die noch kein anderer Bereich nutzt. */
const channels = computed(() => state.value?.discord.channels.filter((c) => !state.value!.boards.some((b) => b.channel === c.id && b.id !== edited.value?.id)) ?? [])

const sync = computed(() => {
  const s = state.value
  if (!s) return ''
  if (!s.options.discord) return 'Der Abgleich ist ausgeschaltet.'
  if (!s.discord.online) return 'Der Bot ist nicht verbunden. Sobald er wieder da ist, holt er alles nach.'
  if (!s.discord.ready) return 'Auf dem Discord-Server fehlt noch die Einrichtung der Kanäle („Server und KI“ → „Discord“). Danach legt der Bot die Forenkanäle von selbst an.'
  if (!s.discord.readable) return `Verbunden mit „${s.discord.server}“. Beiträge aus dem Web kommen auf Discord an, umgekehrt nicht: Dafür braucht der Bot im Discord-Entwicklerportal den „Message Content Intent“.`
  return `Verbunden mit „${s.discord.server}“, in beide Richtungen.`
})
function stand(b: ForumBoardAdmin): { text: string; bad?: boolean; good?: boolean } {
  if (!b.synced) return { text: 'nur im Web' }
  if (b.error) return { text: b.error, bad: true }
  if (!b.channel) return { text: 'Kanal wird angelegt' }
  return b.waiting ? { text: `${formatNumber(b.waiting)} werden übertragen` } : { text: 'abgeglichen', good: true }
}
</script>

<template>
  <template v-if="state">
    <div class="boxes">
      <AddressBox :site="state.site" :save="adminApi.forumAddress" :check="adminApi.checkForum" @saved="load" @checked="state.site = $event" />
      <section class="box">
        <h2>Zugang und Discord</h2>
        <form class="part" @submit.prevent="saveOptions">
          <RightBox right="COMMUNICATION_FORUM">
          <label class="check"><input v-model="options.open" type="checkbox" /> Forum für Spieler geöffnet</label>
          <label class="check"><input v-model="options.guests" type="checkbox" /> Auch ohne Anmeldung lesen, dann finden es Suchmaschinen</label>
          <label class="check"><input v-model="options.discord" type="checkbox" /> Mit Discord abgleichen</label>
          <label class="check"><input v-model="options.discordNames" type="checkbox" :disabled="!options.discord" /> Namen von Discord zeigen, wenn kein Spielkonto verknüpft ist</label>
          <p class="muted">{{ sync }}</p>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !optionsChanged">Speichern</button></div>
          </RightBox>
        </form>
        <p class="muted">Wie viel jemand am Tag schreiben darf, steht unter „System“ → „Spieleinstellungen“ → „Forum“.</p>
      </section>
    </div>

    <div class="page-head"><h2 class="head">Bereiche</h2><button v-if="admin.can('COMMUNICATION_FORUM')" class="btn btn-primary" @click="edit()">Neuer Bereich</button></div>
    <div v-if="state.boards.length" class="scroll">
      <table class="table">
        <thead><tr><th>Bereich</th><th>Themen eröffnet</th><th class="num">Themen</th><th class="num">Beiträge</th><th>Discord</th><th /></tr></thead>
        <tbody>
          <tr v-for="(b, i) in state.boards" :key="b.id">
            <td>{{ b.name }}<small class="muted">{{ b.description }}</small>
              <span v-if="b.tags.length" class="marks"><span v-for="t in b.tags" :key="t.id" class="tag" :title="t.team ? 'Vergibt nur das Team' : undefined">{{ t.emoji }} {{ t.name }}</span></span></td><td>{{ b.teamOnly ? 'nur das Team' : 'jeder Spieler' }}</td>
            <td class="num">{{ formatNumber(b.topics) }}</td><td class="num">{{ formatNumber(b.posts) }}</td>
            <td><span class="tag state" :class="{ 'tag-bad': stand(b).bad, 'tag-good': stand(b).good }">{{ stand(b).text }}</span></td>
            <td class="tools">
              <button v-if="admin.can('COMMUNICATION_FORUM')" class="btn btn-small" :disabled="busy || !i" :aria-label="`${b.name} nach oben`" @click="move(i, -1)">↑</button>
              <button v-if="admin.can('COMMUNICATION_FORUM')" class="btn btn-small" :disabled="busy || i === state.boards.length - 1" :aria-label="`${b.name} nach unten`" @click="move(i, 1)">↓</button>
              <button class="btn btn-small" @click="edit(b)">{{ admin.can('COMMUNICATION_FORUM') ? 'Bearbeiten' : 'Ansehen' }}</button>
              <button v-if="admin.can('COMMUNICATION_FORUM')" class="btn btn-small" @click="doomed = b; into = ''">Löschen</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-else icon="chat" title="Noch keine Bereiche" />

    <BaseDialog v-if="edited" :title="edited.id ? 'Bereich bearbeiten' : 'Neuer Bereich'" :may-close="admin.mayLeave" @close="edited = undefined">
      <form class="form" @submit.prevent="saveBoard">
        <RightBox right="COMMUNICATION_FORUM">
        <label class="field">Name <input v-model="form.name" class="input" maxlength="60" required /></label>
        <label class="field">Beschreibung <textarea v-model="form.description" class="input" rows="3" maxlength="300" /></label>
        <label class="check"><input v-model="form.teamOnly" type="checkbox" /> Nur das Team eröffnet Themen, antworten darf jeder</label>
        <label class="check"><input v-model="form.synced" type="checkbox" /> Mit einem Forenkanal auf Discord abgleichen</label>
        <label v-if="form.synced" class="field">Kanal
          <select v-model="form.channel" class="input">
            <option value="">Der Bot legt einen eigenen an</option>
            <option v-if="form.channel && !channels.some((c) => c.id === form.channel)" :value="form.channel">Bisheriger Kanal</option>
            <option v-for="c in channels" :key="c.id" :value="c.id">{{ c.name }}</option>
          </select>
        </label>
        <p v-if="form.synced && form.channel && !edited.id" class="muted">Was in diesem Kanal schon steht, holt der Bot ins Forum.</p>
        <fieldset class="marking">
          <legend>Markierungen</legend>
          <p class="muted">Wie die Tags in Forenkanälen auf Discord, höchstens {{ TAGS }}. Abgeglichen wird in beide Richtungen.</p>
          <div v-for="(t, i) in form.tags" :key="t.id ?? `neu${i}`" class="mark">
            <input v-model="t.emoji" class="input emoji" maxlength="32" :placeholder="t.server ? 'Server' : '🙂'" :title="t.server ? 'Eigenes Emoji eures Discord-Servers. Ein anderes hier ersetzt es.' : undefined" :aria-label="`Emoji der ${i + 1}. Markierung`" />
            <input v-model="t.name" class="input" maxlength="20" required placeholder="Name" :aria-label="`Name der ${i + 1}. Markierung`" />
            <label class="check"><input v-model="t.team" type="checkbox" /> nur Team</label>
            <span class="tools">
              <button type="button" class="btn btn-small" :disabled="!i" aria-label="Nach oben" @click="moveTag(i, -1)">↑</button>
              <button type="button" class="btn btn-small" :disabled="i === form.tags.length - 1" aria-label="Nach unten" @click="moveTag(i, 1)">↓</button>
              <button type="button" class="btn btn-small" @click="form.tags.splice(i, 1)">Entfernen</button>
            </span>
          </div>
          <button type="button" class="btn btn-small add" :disabled="form.tags.length >= TAGS" @click="form.tags.push({ id: null, name: '', emoji: '', team: false, server: false })">Markierung hinzufügen</button>
          <label class="check"><input v-model="form.tagRequired" type="checkbox" :disabled="!form.tags.length" /> Ein neues Thema braucht mindestens eine Markierung</label>
        </fieldset>
        <div class="actions"><button class="btn btn-primary" :disabled="busy || !form.name.trim()">Speichern</button></div>
        </RightBox>
      </form>
    </BaseDialog>
    <BaseDialog v-if="doomed" :title="`„${doomed.name}“ löschen`" @close="doomed = undefined">
      <form class="form" @submit.prevent="remove">
        <template v-if="doomed.topics">
          <label class="field">{{ doomed.topics === 1 ? 'Das Thema darin' : `Die ${formatNumber(doomed.topics)} Themen darin` }}
            <select v-model="into" class="input">
              <option value="">endgültig löschen</option>
              <option v-for="b in state.boards.filter((x) => x.id !== doomed!.id)" :key="b.id" :value="b.id">nach „{{ b.name }}“ verschieben</option>
            </select>
          </label>
        </template>
        <p v-else>In diesem Bereich steht nichts.</p>
        <p class="muted">Der Kanal auf Discord bleibt bestehen, dort löschst du ihn selbst.</p>
        <div class="actions">
          <ConfirmButton v-if="doomed.topics && !into" title="Endgültig löschen" :text="`Alle ${formatNumber(doomed.topics)} Themen mit ${formatNumber(doomed.posts)} Beiträgen verschwinden aus dem Forum. Das lässt sich nicht rückgängig machen.`" word="LÖSCHEN" :disabled="busy" @confirm="remove">Bereich und Themen löschen</ConfirmButton>
          <button v-else class="btn btn-primary" :disabled="busy">Bereich löschen</button>
        </div>
      </form>
    </BaseDialog>
  </template>
</template>

<style scoped>
.part { display: grid; gap: 10px; }
.head { margin-right: auto; }
td small { display: block; max-width: 420px; }
.state { white-space: normal; }
.marks { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 5px; }
.marking { display: grid; gap: 8px; margin: 0; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius); }
.mark { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 8px; }
.mark .input { flex: 1 1 120px; min-width: 0; }
.mark .emoji { flex: 0 0 68px; text-align: center; }
.add { justify-self: start; }
.tools { white-space: nowrap; }
.tools .btn + .btn { margin-left: 6px; }
</style>
