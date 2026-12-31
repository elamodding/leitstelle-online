<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useGame } from '@/game'
import { formatDateTime, formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import MissionForm from '../components/MissionForm.vue'
import TargetSearch from '../components/TargetSearch.vue'
import TemplatePicker from '../components/TemplatePicker.vue'
import { useAdmin } from '../store'
import type { DeployRequest, GlobalArea, MissionContent, Named } from '../types'
import type { Drawing, Shapes } from './shapes'

const props = defineProps<{ shapes: Shapes; areas: GlobalArea[] }>()
const drawing = defineModel<Drawing>('drawing')
const emit = defineEmits<{ sent: []; reset: [shape: Drawing] }>()

const admin = useAdmin()
const game = useGame()
const form = reactive({
  audience: 'PLAYER' as DeployRequest['audience'],
  target: undefined as Named | undefined,
  players: [] as Named[],
  place: 'POINT' as DeployRequest['place'],
  source: 'template' as 'template' | 'random' | 'custom',
  template: '',
  count: 1,
  scale: 0,
  bonus: 0,
  special: 'ADMIN' as 'ADMIN' | 'EVENT',
  disguised: false,
  notice: '',
  activeOnly: true,
  asCall: false,
  planned: false,
  /** Nur globale Lagen: `auto` rechnet die Vorlaufzeit des Raums selbst hinzu. */
  begin: 'auto' as 'auto' | 'own' | 'now',
  /** `NEW`, `NONE` oder die Nummer eines vorhandenen Raums. */
  room: -1,
  at: '',
})
const custom = ref<MissionContent>({
  keyword: '', org: 'fire', description: '', requirements: [], durationSeconds: 300, credits: 1000,
})
const busy = ref(false)
/** Jeder gesuchte Spieler wandert sofort in die Auswahl. */
const wanted = ref<Named>()
watch(wanted, (player) => {
  if (!player) return
  if (!form.players.some((p) => p.id === player.id)) form.players.push(player)
  // Erst wenn das Suchfeld die Auswahl kennt, merkt es, dass es sich leeren soll.
  void nextTick(() => (wanted.value = undefined))
})

const isAlliance = computed(() => form.audience === 'ALLIANCE')
const isGlobal = computed(() => form.audience === 'GLOBAL')
/** Beides wird zur Großlage: ein gemeinsamer Einsatz ohne Notruf, mit Ort auf der Karte. */
const isMajor = computed(() => isAlliance.value || isGlobal.value)
const NEW = -1
const NONE = 0
/** So lange vorher öffnet der Raum, damit sich alle sammeln können. */
const stagingHours = computed(() => admin.choices?.globalStagingHours ?? 0)
/** Ohne das Recht für Bereitstellungsräume beginnt eine globale Lage ohne eigenen Raum. */
const canStage = computed(() => admin.can('LIVE_STAGING'))
if (!canStage.value) form.room = NONE
const newRoom = computed(() => isGlobal.value && form.room === NEW)
/** Der gewählte Raum kann sich inzwischen aufgelöst haben. */
const roomGone = computed(() => isGlobal.value && form.room > NONE && !props.areas.some((a) => a.area.id === form.room))
const own = computed(() => (isGlobal.value ? form.begin === 'own' : form.planned))
const isPlanned = computed(() => own.value || isGlobal.value && form.begin === 'auto' && stagingHours.value > 0)
function localTime(ms: number) {
  const date = new Date(ms)
  return new Date(ms - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16)
}
/** Von jetzt an gerechnet, läuft beim Ausfüllen mit. */
const automatic = computed(() => new Date(game.now + stagingHours.value * 3_600_000))
/** Zufällig gewählt wird nur für Spieler, eine Großlage braucht eine Vorlage. */
const isRandom = computed(() => form.source === 'random' && !isMajor.value)
const isBroad = computed(() => form.audience === 'REGION' || form.audience === 'ALL')
/** Ein gemeinsamer Einsatz wird zur Großlage, andere Empfänger bekommen normale Einsätze. */
const templates = computed(() => admin.choices?.templates.filter((t) => t.major === isMajor.value) ?? [])
const chosen = computed(() => templates.value.find((t) => t.key === form.template))

/** Eine globale Lage sehen ohnehin alle. */
const hidden = computed(() => form.disguised && !isGlobal.value)
// Gewöhnliche Einsätze gehen meist als Notruf ein, dann soll es der getarnte auch.
watch(() => form.disguised, (now) => { if (now) form.asCall = true })

/** Nur Vorlagen mit Meldebild lassen sich als Notruf senden, eine Großlage nie. */
const canCall = computed(() => !isMajor.value && (isRandom.value || form.source === 'template' && !!chosen.value?.call))

watch(templates, (list) => {
  if (!list.some((t) => t.key === form.template)) form.template = list[0]?.key ?? ''
}, { immediate: true })
watch(() => form.audience, () => {
  form.target = undefined
  if (isMajor.value && form.place === 'STATION') form.place = 'POINT'
  if (isMajor.value && form.source === 'random') form.source = 'template'
  if (isGlobal.value && !stagingHours.value) form.begin = 'now'
})
// Zufällige Einsätze liegen am besten dort, wo sie auch von selbst entstünden.
watch(isRandom, (random) => {
  if (!random) return
  form.place = 'STATION'
  if (form.count === 1) form.count = 5
})
watch(own, (value) => {
  if (value) form.at ||= localTime(isGlobal.value ? automatic.value.getTime() : game.now + 3_600_000)
})
// Das Zeichnen folgt der Auswahl: zuerst die Region der Empfänger, danach der Ort.
watch([() => form.audience, () => form.place], () => {
  drawing.value = form.audience === 'REGION' && props.shapes.region.length < 3 ? 'region' : placeShape()
}, { immediate: true })

function placeShape(): Drawing | undefined {
  return form.place === 'POINT' ? 'point' : form.place === 'AREA' ? 'area' : undefined
}

const problem = computed(() => {
  if ((form.audience === 'PLAYER' || isAlliance.value) && !form.target) return 'Empfänger fehlt'
  if (form.audience === 'PLAYERS' && !form.players.length) return 'Empfänger fehlen'
  if (form.audience === 'REGION' && props.shapes.region.length < 3) return 'Region braucht drei Punkte'
  if (form.place === 'POINT' && !props.shapes.point) return 'Ort auf der Karte fehlt'
  if (form.place === 'AREA' && props.shapes.area.length < 3) return 'Gebiet braucht drei Punkte'
  if (form.source === 'template' && !form.template) return 'Vorlage fehlt'
  if (newRoom.value && !props.shapes.staging) return 'Ort für den Bereitstellungsraum fehlt'
  if (roomGone.value) return 'Den gewählten Bereitstellungsraum gibt es nicht mehr'
  if (own.value && !form.at) return 'Startzeit fehlt'
  return ''
})

async function send() {
  if (problem.value) return
  busy.value = true
  const result = await admin.attempt(() => adminApi.deploy({
    audience: form.audience,
    audienceId: form.target?.id,
    audienceIds: form.audience === 'PLAYERS' ? form.players.map((p) => p.id) : undefined,
    random: isRandom.value,
    region: form.audience === 'REGION' ? props.shapes.region : undefined,
    place: form.place,
    point: form.place === 'POINT' ? props.shapes.point : undefined,
    area: form.place === 'AREA' ? props.shapes.area : undefined,
    template: form.source === 'template' ? form.template : undefined,
    custom: form.source === 'custom' ? custom.value : undefined,
    count: isGlobal.value ? 1 : form.count,
    scale: isGlobal.value ? form.scale : 0,
    bonus: form.bonus,
    special: hidden.value ? 'HIDDEN' : form.special,
    notice: hidden.value ? undefined : form.notice.trim() || undefined,
    asCall: canCall.value && form.asCall,
    activeOnly: isBroad.value && form.activeOnly,
    staging: newRoom.value ? props.shapes.staging : undefined,
    stagingId: isGlobal.value && form.room > NONE ? form.room : undefined,
    at: own.value ? new Date(form.at).toISOString() : isPlanned.value ? automatic.value.toISOString() : undefined,
  }))
  busy.value = false
  if (!result) return
  game.toast(isPlanned.value ? 'Einsatz geplant' : isGlobal.value ? 'Globale Großschadenslage gestartet' : `Einsatz gesendet, Empfänger: ${formatNumber(result.recipients)}`, 'success')
  emit('sent')
}
</script>

<template>
  <form class="form" @submit.prevent="send">
    <h2>Einsatz erstellen</h2>
    <div class="fields">
      <label class="field">Empfänger
        <select v-model="form.audience" class="input">
          <option value="PLAYER">Ein Spieler</option>
          <option value="PLAYERS">Mehrere ausgewählte Spieler</option>
          <option value="ALLIANCE">Ein Verbund (Großlage)</option>
          <option value="REGION">Spieler in einer Region</option>
          <option value="ALL">Alle Spieler, jeder für sich</option>
          <option value="GLOBAL">Alle gemeinsam (globale Großschadenslage)</option>
        </select>
      </label>
      <TargetSearch v-if="form.audience === 'PLAYER'" key="players" v-model="form.target" kind="players" label="Spieler" />
      <div v-else-if="form.audience === 'PLAYERS'" class="picker">
        <TargetSearch v-model="wanted" kind="players" label="Spieler hinzufügen" />
        <ul v-if="form.players.length" class="chosen" aria-label="Ausgewählte Spieler">
          <li v-for="player in form.players" :key="player.id" class="tag">
            {{ player.name }}
            <button type="button" :aria-label="`${player.name} entfernen`" @click="form.players = form.players.filter((p) => p.id !== player.id)">×</button>
          </li>
        </ul>
      </div>
      <TargetSearch v-else-if="isAlliance" key="alliances" v-model="form.target" kind="alliances" label="Verbund" />
      <label v-if="isGlobal" class="field">Umfang <input v-model.number="form.scale" class="input" type="number" min="0" max="50" required />
        <small>0 = passend zu den aktiven Spielern, gerade {{ admin.choices?.globalScale ?? 1 }}. Anforderungen, Patienten und Credits der Vorlage gelten mal diesem Wert.</small></label>
      <label v-if="isBroad" class="check"><input v-model="form.activeOnly" type="checkbox" /> Nur gerade aktive Spieler</label>
    </div>
    <div v-if="form.audience === 'REGION'" class="actions">
      <button type="button" class="btn btn-small" :aria-pressed="drawing === 'region'" @click="drawing = 'region'">Region zeichnen ({{ shapes.region.length }} Punkte)</button>
      <button type="button" class="btn btn-small" :disabled="!shapes.region.length" @click="emit('reset', 'region')">Region leeren</button>
    </div>

    <div class="fields">
      <label class="field">Ort
        <select v-model="form.place" class="input">
          <option value="POINT">Punkt auf der Karte</option>
          <option value="AREA">Verteilt in einem Gebiet</option>
          <option value="STATION" :disabled="isMajor">Nahe einer Wache des Spielers</option>
        </select>
      </label>
      <label v-if="!isGlobal" class="field">Anzahl{{ isBroad || form.audience === 'PLAYERS' ? ' je Spieler' : '' }} <input v-model.number="form.count" class="input" type="number" min="1" max="200" required /></label>
    </div>
    <div v-if="form.place === 'POINT'" class="actions">
      <button type="button" class="btn btn-small" :aria-pressed="drawing === 'point'" @click="drawing = 'point'">{{ shapes.point ? 'Punkt ändern' : 'Punkt setzen' }}</button>
      <span class="muted">{{ shapes.point ? `${shapes.point.lat.toFixed(4)}, ${shapes.point.lon.toFixed(4)}` : 'Klicke auf die Karte' }}</span>
    </div>
    <div v-else-if="form.place === 'AREA'" class="actions">
      <button type="button" class="btn btn-small" :aria-pressed="drawing === 'area'" @click="drawing = 'area'">Gebiet zeichnen ({{ shapes.area.length }} Punkte)</button>
      <button type="button" class="btn btn-small" :disabled="!shapes.area.length" @click="emit('reset', 'area')">Gebiet leeren</button>
    </div>

    <div v-if="isGlobal" class="field">
      <label class="field">Bereitstellungsraum für alle Spieler
        <select v-model="form.room" class="input" :disabled="!canStage">
          <option :value="NEW">Neuen Raum einrichten</option>
          <option v-for="{ area, vehicles } in areas" :key="area.id" :value="area.id">Vorhandener: {{ area.name }} ({{ vehicles.length }} Fahrzeuge)</option>
          <option :value="NONE">Ohne Bereitstellungsraum</option>
        </select>
      </label>
      <small v-if="!canStage">Einen Raum einrichten darf nur, wer „Bereitstellungsräume verwalten“ hat.</small>
      <div v-if="newRoom" class="actions">
        <button type="button" class="btn btn-small" :aria-pressed="drawing === 'staging'" @click="drawing = 'staging'">{{ shapes.staging ? 'Ort ändern' : 'Ort setzen' }}</button>
        <span class="muted">{{ shapes.staging ? `${shapes.staging.lat.toFixed(4)}, ${shapes.staging.lon.toFixed(4)}` : 'Klicke auf die Karte, am besten in der Nähe des Einsatzortes' }}</span>
      </div>
      <small v-if="newRoom">Er nimmt Fahrzeuge aus ganz Deutschland auf und verschwindet mit dem Ende der Lage.</small>
    </div>

    <div class="actions" role="group" aria-label="Art des Einsatzes">
      <label class="check"><input v-model="form.source" type="radio" value="template" /> Vorlage</label>
      <label v-if="!isMajor" class="check"><input v-model="form.source" type="radio" value="random" /> Zufällig gemischt</label>
      <label class="check"><input v-model="form.source" type="radio" value="custom" /> Frei definiert</label>
    </div>
    <TemplatePicker v-if="form.source === 'template'" v-model="form.template" :templates="templates" label="Vorlage" />
    <p v-else-if="form.source === 'random'" class="muted">Jeder Spieler bekommt verschiedene Einsätze auf einmal, und nur solche, die bei seinen Wachen, Fahrzeugen und dem Wetter gerade auch von selbst entstehen könnten. Erst wenn es davon weniger gibt als bestellt, wiederholt sich einer.</p>
    <MissionForm v-else v-model="custom" single :major="isMajor" />

    <div class="fields">
      <label class="field">Sonderbelohnung <input v-model.number="form.bonus" class="input" type="number" min="0" max="10000000" required /></label>
      <label v-if="!hidden" class="field">Kennzeichnung <select v-model="form.special" class="input"><option value="ADMIN">Admin-Einsatz</option><option value="EVENT">Event</option></select></label>
      <div v-if="!isGlobal" class="field full">
        <label class="check"><input v-model="form.disguised" type="checkbox" /> Tarnen: sieht für Spieler aus wie ein ganz normaler Einsatz</label>
        <small v-if="hidden">Kein Schild „Admin-Einsatz“, kein Hinweis, und eine Sonderbelohnung steckt einfach in der Vergütung. {{ isAlliance ? 'Für den Verbund sieht es aus, als hätte seine Leitung die Großlage gestartet. ' : '' }}Hier im Leitstand steht „Getarnt“, und im Protokoll bleibt, wer ihn erstellt hat.</small>
      </div>
      <label v-if="!hidden" class="field full">Hinweis als Banner mit Ton (optional) <input v-model="form.notice" class="input" maxlength="200" /></label>
      <label v-if="canCall" class="check"><input v-model="form.asCall" type="checkbox" /> Als Notruf, den der Spieler erst abfragen muss{{ isRandom ? ' (wo es ein Meldebild gibt)' : '' }}</label>
      <label v-if="isGlobal" class="field">Beginn
        <select v-model="form.begin" class="input">
          <option v-if="stagingHours" value="auto">Automatisch in {{ stagingHours }} Stunden</option>
          <option value="own">Eigene Zeit</option>
          <option value="now">Sofort</option>
        </select>
        <small v-if="form.begin === 'auto' && stagingHours">Beginnt {{ formatDateTime(automatic.toISOString()) }}. {{ form.room === NONE ? '' : 'Der Raum steht ab jetzt allen offen.' }}</small>
        <small v-else-if="form.begin === 'own' && form.room !== NONE">Der Raum öffnet {{ stagingHours }} Stunden vorher, bei weniger Zeit sofort.</small>
      </label>
      <label v-else class="check"><input v-model="form.planned" type="checkbox" /> Später starten</label>
      <label v-if="own" class="field">Startzeit <input v-model="form.at" class="input" type="datetime-local" required /></label>
    </div>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !!problem">{{ isPlanned ? 'Einplanen' : 'Einsatz senden' }}</button>
      <span class="muted" role="status">{{ problem }}</span>
    </div>
  </form>
</template>

<style scoped>
.picker { display: grid; gap: 8px; align-content: start; }
.chosen { display: flex; flex-wrap: wrap; gap: 6px; margin: 0; padding: 0; list-style: none; }
.chosen button { padding: 0 4px; background: none; border: 0; color: inherit; font-size: 1.1em; cursor: pointer; }
</style>
