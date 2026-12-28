<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { ForumBoardAdmin, ForumDraft, ForumState } from '../../types'
import { useUnsaved } from '../../unsaved'

const admin = useAdmin()
const state = ref<ForumState>()
const busy = ref(false)

const options = reactive({ open: true, guests: true, discord: true, discordNames: true })
const address = reactive({ address: '', shown: 'AUTO' as ForumState['site']['shown'] })
const optionsChanged = computed(() => !!state.value && JSON.stringify(options) !== JSON.stringify(pick(state.value.options)))
const addressChanged = computed(() => !!state.value && (address.address.trim() !== state.value.site.typed || address.shown !== state.value.site.shown))
const pick = (o: ForumState['options']) => ({ open: o.open, guests: o.guests, discord: o.discord, discordNames: o.discordNames })

function take(fresh?: ForumState) {
  if (!fresh) return
  state.value = fresh
  Object.assign(options, pick(fresh.options))
  Object.assign(address, { address: fresh.site.typed, shown: fresh.site.shown })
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
const saveAddress = () => work('Adresse gespeichert', async () => { await adminApi.forumAddress({ ...address }); await adminApi.checkForum() })
async function check() {
  busy.value = true
  const site = await admin.attempt(adminApi.checkForum)
  busy.value = false
  if (site && state.value) state.value.site = site
}

const edited = ref<{ id?: number }>()
const form = reactive<ForumDraft>({ name: '', description: '', teamOnly: false, synced: true, channel: '' })
const original = ref('')
useUnsaved(() => optionsChanged.value || addressChanged.value || (!!edited.value && JSON.stringify(form) !== original.value))
function edit(board?: ForumBoardAdmin) {
  Object.assign(form, { name: board?.name ?? '', description: board?.description ?? '', teamOnly: board?.teamOnly ?? false, synced: board?.synced ?? true, channel: board?.channel ?? '' })
  original.value = JSON.stringify(form)
  edited.value = { id: board?.id }
}
async function saveBoard() {
  const id = edited.value?.id
  if (await work('Bereich gespeichert', () => (id ? adminApi.saveForumBoard(id, { ...form }) : adminApi.addForumBoard({ ...form })))) edited.value = undefined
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
      <section class="box">
        <h2>Adresse</h2>
        <p v-if="state.site.url"><a :href="state.site.url" target="_blank" rel="noopener">{{ state.site.url }}</a>{{ ' ' }}<span v-if="state.site.reachable !== null" class="tag" :class="state.site.reachable ? 'tag-good' : 'tag-bad'">{{ state.site.reachable ? 'erreichbar' : 'nicht erreichbar' }}</span></p>
        <p v-else class="muted">Noch keine Adresse. Trage hier eine ein oder gib dem Spiel zuerst eine Domain.</p>
        <p v-if="state.site.problem">{{ state.site.problem }}</p>
        <p v-if="state.site.checkedAt" class="muted">Geprüft {{ formatStamp(state.site.checkedAt) }}. {{ state.site.linked ? 'Der Link steht im Spiel in der Seitenleiste.' : 'Im Spiel steht zurzeit kein Link.' }}</p>
        <form v-if="admin.can('SYSTEM')" class="part" @submit.prevent="saveAddress">
          <label class="field">Andere Adresse, leer für die Subdomain „forum.“ <input v-model="address.address" class="input" maxlength="200" placeholder="https://forum.example.de" autocomplete="off" /></label>
          <label class="field">Link im Spiel <select v-model="address.shown" class="input"><option value="AUTO">Sobald die Adresse erreichbar ist</option><option value="ON">Immer</option><option value="OFF">Nie</option></select></label>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !addressChanged">Speichern</button><button type="button" class="btn" :disabled="busy || !state.site.url" @click="check">Jetzt prüfen</button></div>
        </form>
        <p v-else class="muted">Die Adresse ändert nur, wer das Recht für Wartung und Spieleinstellungen hat.</p>
      </section>
      <section class="box">
        <h2>Zugang und Discord</h2>
        <form class="part" @submit.prevent="saveOptions">
          <label class="check"><input v-model="options.open" type="checkbox" /> Forum für Spieler geöffnet</label>
          <label class="check"><input v-model="options.guests" type="checkbox" /> Auch ohne Anmeldung lesen, dann finden es Suchmaschinen</label>
          <label class="check"><input v-model="options.discord" type="checkbox" /> Mit Discord abgleichen</label>
          <label class="check"><input v-model="options.discordNames" type="checkbox" :disabled="!options.discord" /> Namen von Discord zeigen, wenn kein Spielkonto verknüpft ist</label>
          <p class="muted">{{ sync }}</p>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !optionsChanged">Speichern</button></div>
        </form>
        <p class="muted">Wie viel jemand am Tag schreiben darf, steht unter „System“ → „Spieleinstellungen“ → „Forum“.</p>
      </section>
    </div>

    <div class="page-head"><h2 class="head">Bereiche</h2><button class="btn btn-primary" @click="edit()">Neuer Bereich</button></div>
    <div v-if="state.boards.length" class="scroll">
      <table class="table">
        <thead><tr><th>Bereich</th><th>Themen eröffnet</th><th class="num">Themen</th><th class="num">Beiträge</th><th>Discord</th><th /></tr></thead>
        <tbody>
          <tr v-for="(b, i) in state.boards" :key="b.id">
            <td>{{ b.name }}<small class="muted">{{ b.description }}</small></td><td>{{ b.teamOnly ? 'nur das Team' : 'jeder Spieler' }}</td>
            <td class="num">{{ formatNumber(b.topics) }}</td><td class="num">{{ formatNumber(b.posts) }}</td>
            <td><span class="tag state" :class="{ 'tag-bad': stand(b).bad, 'tag-good': stand(b).good }">{{ stand(b).text }}</span></td>
            <td class="tools">
              <button class="btn btn-small" :disabled="busy || !i" :aria-label="`${b.name} nach oben`" @click="move(i, -1)">↑</button>
              <button class="btn btn-small" :disabled="busy || i === state.boards.length - 1" :aria-label="`${b.name} nach unten`" @click="move(i, 1)">↓</button>
              <button class="btn btn-small" @click="edit(b)">Bearbeiten</button>
              <button class="btn btn-small" @click="doomed = b; into = ''">Löschen</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">Noch keine Bereiche.</p>

    <BaseDialog v-if="edited" :title="edited.id ? 'Bereich bearbeiten' : 'Neuer Bereich'" :may-close="admin.mayLeave" @close="edited = undefined">
      <form class="form" @submit.prevent="saveBoard">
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
        <div class="actions"><button class="btn btn-primary" :disabled="busy || !form.name.trim()">Speichern</button></div>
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
.tools { white-space: nowrap; }
.tools .btn + .btn { margin-left: 6px; }
</style>
