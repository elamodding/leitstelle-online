<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import { trainingName } from '@/lib/staff'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import PageTitle from '../components/PageTitle.vue'
import TargetSearch from '../components/TargetSearch.vue'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import type { BulkOverview, BulkRequest, Named } from '../types'

const POLL_MS = 2000
const LABELS: Record<BulkRequest['action'], string> = { CREDITS: 'Credits', TRAINING: 'Ausbildung', MESSAGE: 'Nachricht', MISSIONS: 'Einsätze beenden', VEHICLES: 'Alle Fahrzeuge auf Status 2' }
const admin = useAdmin()
const form = reactive({ action: 'CREDITS' as BulkRequest['action'], audience: 'all', amount: 10000, training: '', title: '', text: '', reward: true })
const alliance = ref<Named>()
const players = ref<Named[]>([])
const wanted = ref<Named>()
watch(wanted, (player) => {
  if (!player) return
  if (!players.value.some((p) => p.id === player.id)) players.value.push(player)
  wanted.value = undefined
})
const preview = ref<{ count: number; request: BulkRequest; audience: string }>()
const runs = ref<BulkOverview[]>()
const busy = ref(false)
let timer: ReturnType<typeof setTimeout> | undefined
let disposed = false

const valid = computed(() => {
  if (form.audience === 'alliance' && !alliance.value) return false
  if (form.audience === 'players' && !players.value.length) return false
  if (!form.text.trim()) return false
  if (form.action === 'CREDITS') return Number.isInteger(form.amount) && form.amount >= 1 && form.amount <= 100_000_000
  if (form.action === 'MISSIONS' || form.action === 'VEHICLES') return true
  return form.action === 'TRAINING' ? form.training !== '' : form.title.trim() !== ''
})

/** Beschreibt, was passiert. */
function summary(request: BulkRequest): string {
  if (request.action === 'CREDITS') return `${formatNumber(request.amount ?? 0)} Credits`
  if (request.action === 'TRAINING') return `Ausbildung ${trainingName(request.training ?? '', admin.choices?.trainings ?? [])}`
  if (request.action === 'MISSIONS') return `Offene Einsätze beenden${request.keepMajor ? ' (außer Großlagen und globalen Lagen)' : ''}, ${request.handled ? 'Belohnung nur für geleistete Arbeit' : request.reward ? 'mit Belohnung' : 'ohne Belohnung'}`
  if (request.action === 'VEHICLES') return LABELS.VEHICLES
  return `Nachricht „${request.title ?? ''}“`
}

function audienceOf({ allianceId, userIds, rankFrom, rankTo }: BulkRequest): string {
  if (userIds) return userIds.length === 1 ? `Spieler Nr. ${userIds[0]}` : `${formatNumber(userIds.length)} Spieler`
  if (allianceId !== undefined) return `Verbund Nr. ${allianceId}`
  return rankFrom === undefined && rankTo === undefined ? 'Alle' : `Nach Rang (${admin.rankSpan(rankFrom, rankTo)})`
}

async function load() {
  clearTimeout(timer)
  const result = await admin.attempt(adminApi.bulk)
  if (disposed) return
  if (result) runs.value = result
  // Nach einem Fehler weiter versuchen, solange zuletzt noch ein Lauf offen war.
  if (runs.value?.some((r) => !r.finishedAt)) {
    clearTimeout(timer)
    timer = setTimeout(load, POLL_MS)
  }
}
onMounted(load)
onBeforeUnmount(() => {
  disposed = true
  clearTimeout(timer)
})

async function check() {
  if (!valid.value) return
  const allianceId = form.audience === 'alliance' ? alliance.value?.id : undefined
  const chosen = form.audience === 'players' ? [...players.value] : undefined
  const request: BulkRequest = {
    action: form.action,
    allianceId,
    userIds: chosen?.map((p) => p.id),
    // Der Server erwartet das Feld auch ohne Betrag.
    amount: form.action === 'CREDITS' ? form.amount : 0,
    training: form.action === 'TRAINING' ? form.training : undefined,
    title: form.action === 'MESSAGE' ? form.title.trim() : undefined,
    text: form.text.trim(),
    reward: form.action === 'MISSIONS' ? form.reward : undefined,
  }
  const audience = chosen ? chosen.map((p) => p.name).join(', ') : allianceId === undefined ? 'alle Spieler' : `Verbund ${alliance.value?.name ?? ''}`
  busy.value = true
  const result = await admin.attempt(() => adminApi.bulkCount(request))
  busy.value = false
  if (result) preview.value = { count: result.count, request, audience }
}

async function start() {
  const request = preview.value?.request
  if (!request || busy.value) return
  busy.value = true
  const done = await admin.run('Massenaktion gestartet', () => adminApi.startBulk(request))
  busy.value = false
  if (!done) return
  preview.value = undefined
  form.text = ''
  form.title = ''
  await load()
}
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <form class="box" @submit.prevent="check">
      <div class="fields">
        <label class="field">Aktion
          <select v-model="form.action" class="input"><option v-for="(label, key) in LABELS" :key="key" :value="key">{{ label }}</option></select>
        </label>
        <label class="field">{{ form.action === 'MISSIONS' || form.action === 'VEHICLES' ? `${form.action === 'MISSIONS' ? 'Einsätze' : 'Fahrzeuge'} von` : 'Empfänger' }}
          <select v-model="form.audience" class="input"><option value="all">Alle Spieler</option><option value="alliance">Ein Verbund</option><option value="players">Einzelne Spieler</option></select>
        </label>
        <TargetSearch v-if="form.audience === 'alliance'" v-model="alliance" kind="alliances" label="Verbund" />
        <div v-if="form.audience === 'players'" class="picker">
          <TargetSearch v-model="wanted" kind="players" label="Spieler hinzufügen" />
          <ul v-if="players.length" class="chosen" aria-label="Ausgewählte Spieler">
            <li v-for="player in players" :key="player.id" class="tag">
              {{ player.name }}
              <button type="button" :aria-label="`${player.name} entfernen`" @click="players = players.filter((p) => p.id !== player.id)">×</button>
            </li>
          </ul>
        </div>
        <label v-if="form.action === 'CREDITS'" class="field">Credits je Spieler <input v-model.number="form.amount" class="input" type="number" min="1" max="100000000" required /></label>
        <label v-if="form.action === 'TRAINING'" class="field">Ausbildung
          <select v-model="form.training" class="input" required>
            <option value="" disabled>Bitte wählen</option>
            <option v-for="t in admin.choices?.trainings" :key="t.key" :value="t.key">{{ t.name }}</option>
          </select>
        </label>
        <label v-if="form.action === 'MESSAGE'" class="field">Betreff <input v-model="form.title" class="input" maxlength="100" required /></label>
        <label v-if="form.action === 'MISSIONS'" class="field">Belohnung
          <select v-model="form.reward" class="input">
            <option :value="true">Mit voller Vergütung</option>
            <option :value="false">Ohne Belohnung</option>
          </select>
        </label>
        <p v-if="form.action === 'MISSIONS'" class="muted full">Beendet jeden Einsatz, der beim Start offen ist, {{ form.audience === 'all' ? 'auch Großlagen und globale Lagen' : form.audience === 'alliance' ? 'auch Großlagen des Verbunds' : 'aber keine Großlagen' }}. Alle Fahrzeuge rücken ein. Neue Einsätze kommen danach wie gewohnt.</p>
        <p v-if="form.action === 'VEHICLES'" class="muted full">Holt jedes Fahrzeug sofort auf seine Wache, auch von der Fahrt, vom Einsatz, vom Krankenhaus und aus dem Bereitstellungsraum. Vorgemerkte Folgeeinsätze entfallen, Personen an Bord gelten als übergeben. Die Einsätze bleiben offen und brauchen neue Fahrzeuge. Auf Status 6 bleibt nur, was gerade nicht ausrücken kann: außer Dienst, außerhalb der Dienstzeit, im Umbau oder ohne genug Personal.</p>
        <label class="field full">{{ form.action === 'MESSAGE' ? 'Nachricht' : 'Begründung' }}
          <textarea v-model="form.text" class="input" :maxlength="form.action === 'CREDITS' ? 200 : 4000" rows="3" required />
        </label>
      </div>
      <div class="actions"><button class="btn btn-primary" :disabled="busy || !valid">Vorschau</button></div>
    </form>

    <BaseDialog v-if="preview" title="Massenaktion starten" @close="preview = undefined">
      <form class="form" @submit.prevent="start">
        <dl class="facts">
          <dt>Aktion</dt><dd>{{ summary(preview.request) }}</dd>
          <dt>{{ preview.request.action === 'MISSIONS' ? 'Einsätze von' : preview.request.action === 'VEHICLES' ? 'Fahrzeuge von' : 'Empfänger' }}</dt><dd>{{ preview.audience }}</dd>
          <dt>{{ preview.request.action === 'MISSIONS' ? 'Einsätze' : 'Spieler' }}</dt><dd><strong>{{ formatNumber(preview.count) }}</strong></dd>
          <dt>{{ preview.request.action === 'MESSAGE' ? 'Text' : 'Begründung' }}</dt><dd>{{ preview.request.text }}</dd>
        </dl>
        <div class="actions">
          <button class="btn btn-primary" :disabled="busy || !preview.count">Jetzt starten</button>
          <button type="button" class="btn" @click="preview = undefined">Abbrechen</button>
        </div>
      </form>
    </BaseDialog>

    <h2>Läufe</h2>
    <div v-if="runs?.length" class="scroll">
      <table class="table">
        <thead><tr><th>Start</th><th>Wer</th><th>Aktion</th><th>Empfänger</th><th>Fortschritt</th><th class="num">Übersprungen</th><th>Ende</th></tr></thead>
        <tbody>
          <tr v-for="run in runs" :key="run.id">
            <td>{{ formatStamp(run.createdAt) }}</td>
            <td>{{ run.createdBy ?? '–' }}</td>
            <td>{{ summary(run.request) }}<small v-if="run.request.handled" class="muted"> ({{ run.request.text }})</small></td>
            <td>{{ audienceOf(run.request) }}</td>
            <td class="progress">
              <progress :max="run.total" :value="run.done + run.skipped" :aria-label="`Fortschritt Lauf ${run.id}`" />
              {{ formatNumber(run.done + run.skipped) }} / {{ formatNumber(run.total) }}
            </td>
            <td class="num">{{ run.skipped }}</td>
            <td>{{ run.finishedAt ? formatStamp(run.finishedAt) : 'läuft' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-else-if="runs" icon="people" title="Noch keine Massenaktion">Hier siehst du danach, wie weit ein Lauf ist und wen er übersprungen hat.</EmptyNote>
  </section>
</template>

<style scoped>
.picker { display: grid; gap: 8px; align-content: start; }
.chosen { display: flex; flex-wrap: wrap; gap: 6px; margin: 0; padding: 0; list-style: none; }
.chosen button { padding: 0 4px; background: none; border: 0; color: inherit; font-size: 1.1em; cursor: pointer; }
.progress { white-space: nowrap; font-variant-numeric: tabular-nums; }
</style>
