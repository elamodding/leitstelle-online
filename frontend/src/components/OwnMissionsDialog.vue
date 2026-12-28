<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import type { MissionContent } from '@/admin/types'
import { useGame } from '@/game'
import { confirmLeave } from '@/lib/leave'
import { api } from '@/lib/api'
import { cleanDraft, emptyMission, sameDraft, stateOfMission } from '@/lib/ownMissions'
import type { OwnMission, OwnMissionChoices, OwnMissionOverview } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import OwnMissionCard from './OwnMissionCard.vue'
import OwnMissionEditor from './OwnMissionEditor.vue'
import OwnMissionGallery from './OwnMissionGallery.vue'

/** Einsätze selbst bauen, ausprobieren, einreichen und die anderer Spieler übernehmen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const tab = ref<'mine' | 'gallery'>('mine')
const overview = ref<OwnMissionOverview>()
const choices = ref<OwnMissionChoices>()
const busy = ref(false)

/** Läuft eine Änderung durch, ist die Antwort der neue Stand. */
async function run(action: () => Promise<OwnMissionOverview>): Promise<boolean> {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  if (result) overview.value = result
  return !!result
}
onMounted(() => run(api.ownMissions))

/* Bearbeiten: 0 = neu */
const editing = ref<number>()
const draft = ref<MissionContent>(emptyMission('fire'))
const saved = ref<MissionContent>(emptyMission('fire'))
/** Stand, auf dem die Änderungen beruhen. */
let base = ''
const current = computed(() => overview.value?.missions.find((m) => m.id === editing.value))
const dirty = computed(() => editing.value !== undefined && !sameDraft(draft.value, saved.value))

async function open(mission?: OwnMission) {
  choices.value ??= await game.attempt(api.ownMissionChoices)
  if (!choices.value) return
  reset(mission?.data ?? emptyMission([...game.buildings.values()].map((b) => b.userId === game.me?.id && game.buildingType.get(b.typeId)?.org).find((o) => !!o) || 'fire'))
  base = mission?.updatedAt ?? ''
  editing.value = mission?.id ?? 0
}
function reset(data: MissionContent) {
  saved.value = JSON.parse(JSON.stringify(data)) as MissionContent
  draft.value = JSON.parse(JSON.stringify(data)) as MissionContent
}
async function save() {
  const sent = JSON.stringify(draft.value)
  const data = cleanDraft(draft.value)
  const id = editing.value
  if (id === undefined) return
  const done = await run(async () => {
    if (id) return api.saveOwnMission(id, data, base)
    const made = await api.createOwnMission(data)
    editing.value = made.id
    return made.overview
  })
  const now = current.value
  if (!done || !now) return
  base = now.updatedAt
  // Wer während des Speicherns weitergeschrieben hat, behält seinen Text.
  if (JSON.stringify(draft.value) === sent) reset(now.data)
  else saved.value = JSON.parse(sent) as MissionContent
  game.toast(now.problem ? 'Entwurf gespeichert, es fehlt noch etwas' : 'Einsatz gespeichert', 'success')
}
const leave = () => !dirty.value || confirmLeave('Du hast etwas geändert und noch nicht gespeichert. Trotzdem verlassen?')
function back() {
  if (leave()) editing.value = undefined
}

/* Nach dem Probelauf wartet man auf den Einsatz, er kommt über die Live-Verbindung. */
const waiting = ref<number>()
watch(() => waiting.value !== undefined && game.missions.has(waiting.value), (there) => {
  if (there) game.dialog = { kind: 'mission', id: waiting.value! }
})
async function attempt(buildingId: number, call: boolean) {
  const id = editing.value
  if (!id) return
  await run(async () => {
    const made = await api.tryOwnMission(id, buildingId, call)
    waiting.value = made.id
    return made.overview
  })
}
const trials = computed(() => [...game.missions.values()].filter((m) => m.special === 'TEST' && m.ownerId === game.me?.id))
async function end(id: number) {
  busy.value = true
  await game.attempt(() => api.endOperation(id))
  busy.value = false
}

/* Rückfragen in der Liste */
const asking = ref<{ id: number; what: 'submit' | 'withdraw' | 'delete' }>()
const consent = ref(false)
const own = ref(false)
function ask(mission: OwnMission, what: 'submit' | 'withdraw' | 'delete') {
  consent.value = mission.consent
  own.value = false
  asking.value = { id: mission.id, what }
}
async function agree() {
  if (!asking.value) return
  const { id, what } = asking.value
  const text = { submit: 'Eingereicht. Das Team sieht sich deinen Einsatz an', withdraw: 'Zurückgezogen', delete: 'Gelöscht' }[what]
  if (await run(() => (what === 'submit' ? api.submitOwnMission(id, consent.value) : what === 'withdraw' ? api.withdrawOwnMission(id) : api.deleteOwnMission(id)))) {
    asking.value = undefined
    game.toast(text, 'success')
  }
}
</script>

<template>
  <BaseDialog title="Eigene Einsätze" wide :may-close="leave" @close="emit('close')">
    <OwnMissionEditor
      v-if="overview && choices && editing !== undefined" v-model="draft" :mission="current" :choices="choices"
      :trials-left="overview.trialsLeft" :busy="busy || waiting !== undefined" :dirty="dirty || !editing" @save="save" @back="back" @trial="attempt"
    />
    <template v-else-if="overview">
      <div class="tabs" role="group" aria-label="Bereich">
        <button :aria-pressed="tab === 'mine'" @click="tab = 'mine'">Meine Einsätze</button>
        <button :aria-pressed="tab === 'gallery'" @click="tab = 'gallery'">Galerie</button>
      </div>
      <OwnMissionGallery v-if="tab === 'gallery'" :overview="overview" :busy="busy" :run="run" />
      <div v-else class="body">
        <p v-if="overview.blocked" class="blocked">Das Team hat das Bauen von Einsätzen für dein Konto gesperrt.</p>
        <p class="muted">Bau Einsätze, wie du sie dir wünschst: Lage, Fahrzeuge, Orte, Verletzte, Notruf und mehr. Nach der Prüfung durch das Team stehen sie in der Galerie. Bist du einverstanden, kommen die besten ins Spiel für alle.</p>
        <div class="row">
          <button class="btn btn-primary" :disabled="busy || overview.blocked || overview.missions.length >= overview.maxOwn" @click="open()">Neuen Einsatz bauen</button>
          <span class="muted">{{ overview.missions.length }} von {{ overview.maxOwn }}</span>
        </div>
        <ul v-if="trials.length">
          <li v-for="m in trials" :key="m.id" class="trial"><span>Probelauf: <button class="link" @click="game.dialog = { kind: 'mission', id: m.id }">{{ m.keyword }}</button></span><button class="btn btn-small" :disabled="busy" @click="end(m.id)">Beenden</button></li>
        </ul>
        <ul>
          <OwnMissionCard v-for="m in overview.missions" :key="m.id" :data="{ ...m.data, keyword: m.data.keyword || 'Ohne Stichwort' }" :line="stateOfMission(m)">
            <div v-if="asking?.id === m.id" class="ask">
              <template v-if="asking.what === 'submit'">
                <p>Das Team prüft deinen Einsatz. Danach kann ihn jeder übernehmen, und er entsteht auch bei dir. Spätere Änderungen reichst du neu ein.</p>
                <label class="check"><input v-model="own" type="checkbox" /> Die Texte habe ich selbst geschrieben. Echte Namen und Adressen kommen nicht vor.</label>
                <label class="check"><input v-model="consent" type="checkbox" /> Der Einsatz darf ins Spiel für alle. Das Team darf ihn dafür anpassen, und er bleibt dort auch, wenn ich ihn später lösche.</label>
              </template>
              <p v-else-if="asking.what === 'withdraw'">Der Einsatz verschwindet aus der Galerie und bei allen, die ihn übernommen haben.{{ m.inGame ? ' Im Spiel für alle bleibt er.' : '' }}</p>
              <p v-else>Der Einsatz ist danach weg, auch aus der Galerie.{{ m.inGame ? ' Im Spiel für alle bleibt er.' : '' }}</p>
              <div class="row">
                <button class="btn btn-primary" :disabled="busy || (asking.what === 'submit' && !own)" @click="agree">{{ { submit: 'Einreichen', withdraw: 'Zurückziehen', delete: 'Löschen' }[asking.what] }}</button>
                <button class="btn" @click="asking = undefined">Abbrechen</button>
              </div>
            </div>
            <template v-else>
              <button class="btn" :disabled="busy || overview.blocked" @click="open(m)">Bearbeiten</button>
              <button v-if="!overview.blocked" class="btn" :disabled="busy || !!m.problem" :title="m.problem" @click="ask(m, 'submit')">{{ m.published ? 'Neue Fassung einreichen' : m.submission === 'PENDING' ? 'Neu einreichen' : 'Einreichen' }}</button>
              <button v-if="m.published || m.submission === 'PENDING'" class="btn" @click="ask(m, 'withdraw')">Zurückziehen</button>
              <button class="btn btn-quiet" @click="ask(m, 'delete')">Löschen</button>
              <label v-if="m.published || m.submission === 'PENDING'" class="check" :class="{ wanted: m.asked && !m.consent }"><input type="checkbox" :checked="m.consent" :disabled="busy" @change="run(() => api.consentOwnMission(m.id, ($event.target as HTMLInputElement).checked))" /> Darf ins Spiel für alle{{ m.asked && !m.consent ? ' (das Team bittet darum)' : '' }}</label>
            </template>
          </OwnMissionCard>
        </ul>
        <template v-if="overview.adopted.length">
          <h3>Aus der Galerie übernommen</h3>
          <ul>
            <OwnMissionCard v-for="m in overview.adopted" :key="m.id" :data="m.data" :missing="m.missing" :line="`von ${m.author}${m.key ? ' · inzwischen im Spiel für alle' : ''}`">
              <button class="btn btn-quiet" :disabled="busy" @click="run(() => api.dropMission(m.id))">Wieder ablegen</button>
            </OwnMissionCard>
          </ul>
        </template>
        <p v-if="!overview.missions.length && !overview.adopted.length" class="empty">Du hast noch keinen Einsatz gebaut. Fang einfach an, speichern kannst du jederzeit, oder sieh dich in der Galerie um.</p>
      </div>
    </template>
  </BaseDialog>
</template>

<style scoped>
.tabs { position: sticky; top: 0; z-index: 2; display: flex; padding: 0 10px; background: var(--surface-1); border-bottom: 1px solid var(--line); }
.tabs button { padding: 11px 14px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); }
.tabs [aria-pressed='true'] { border-color: var(--brand-red); color: #fff; font-weight: 600; }
.body { display: grid; gap: 14px; padding: 14px; }
.body p, h3 { margin: 0; }
.blocked { padding: 10px 12px; background: #5a1c20; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
ul { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
.trial { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 8px 12px; background: var(--surface-2); border-left: 3px solid var(--fms-3); }
.ask { display: grid; gap: 8px; width: 100%; padding: 10px; background: var(--surface-3); border-radius: var(--radius); }
.check { display: flex; align-items: flex-start; gap: 8px; }
.wanted { color: var(--fms-3); }
</style>
