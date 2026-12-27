<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import MissionForm from '../components/MissionForm.vue'
import TargetSearch from '../components/TargetSearch.vue'
import { useAdmin } from '../store'
import type { DeployRequest, MissionContent, Named } from '../types'
import type { Drawing, Shapes } from './shapes'

const props = defineProps<{ shapes: Shapes }>()
const drawing = defineModel<Drawing>('drawing')
const emit = defineEmits<{ sent: []; reset: [shape: Drawing] }>()

const admin = useAdmin()
const game = useGame()
const form = reactive({
  audience: 'PLAYER' as DeployRequest['audience'],
  target: undefined as Named | undefined,
  place: 'POINT' as DeployRequest['place'],
  source: 'template' as 'template' | 'custom',
  template: '',
  count: 1,
  scale: 0,
  bonus: 0,
  special: 'ADMIN' as DeployRequest['special'],
  notice: '',
  activeOnly: true,
  asCall: false,
  planned: false,
  at: '',
})
const custom = ref<MissionContent>({
  keyword: '', org: 'fire', description: '', requirements: [], durationSeconds: 300, credits: 1000,
})
const busy = ref(false)

const isAlliance = computed(() => form.audience === 'ALLIANCE')
const isGlobal = computed(() => form.audience === 'GLOBAL')
/** Beides wird zur Großlage: ein gemeinsamer Einsatz ohne Notruf, mit Ort auf der Karte. */
const isMajor = computed(() => isAlliance.value || isGlobal.value)
/** Alle sollen sich vorher sammeln können, deshalb gibt es globale Lagen nur geplant. */
const stagingHours = computed(() => (isGlobal.value ? admin.choices?.globalStagingHours ?? 0 : 0))
function localTime(ms: number) {
  const date = new Date(ms)
  return new Date(ms - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16)
}
const earliest = computed(() => localTime(game.now + stagingHours.value * 3_600_000 + 60_000))
/** Ein Moment Luft fürs Ausfüllen, der Server ist ebenso nachsichtig. */
const GRACE_MS = 10 * 60_000
const isBroad = computed(() => form.audience === 'REGION' || form.audience === 'ALL')
/** Ein gemeinsamer Einsatz wird zur Großlage, andere Empfänger bekommen normale Einsätze. */
const templates = computed(() => admin.choices?.templates.filter((t) => t.major === isMajor.value) ?? [])
const chosen = computed(() => templates.value.find((t) => t.key === form.template))

/** Nur Vorlagen mit Meldebild lassen sich als Notruf senden, eine Großlage nie. */
const canCall = computed(() => form.source === 'template' && !isMajor.value && !!chosen.value?.call)

watch(templates, (list) => {
  if (!list.some((t) => t.key === form.template)) form.template = list[0]?.key ?? ''
}, { immediate: true })
watch(() => form.audience, () => {
  form.target = undefined
  if (isMajor.value && form.place === 'STATION') form.place = 'POINT'
  if (stagingHours.value) {
    form.planned = true
    form.at ||= earliest.value
  }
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
  if (form.audience === 'REGION' && props.shapes.region.length < 3) return 'Region braucht drei Punkte'
  if (form.place === 'POINT' && !props.shapes.point) return 'Ort auf der Karte fehlt'
  if (form.place === 'AREA' && props.shapes.area.length < 3) return 'Gebiet braucht drei Punkte'
  if (form.source === 'template' && !form.template) return 'Vorlage fehlt'
  if (stagingHours.value && !props.shapes.staging) return 'Ort für den Bereitstellungsraum fehlt'
  if (form.planned && !form.at) return 'Startzeit fehlt'
  if (stagingHours.value && form.at < localTime(game.now + stagingHours.value * 3_600_000 - GRACE_MS)) return `Der Beginn muss mindestens ${stagingHours.value} Stunden entfernt sein`
  return ''
})

async function send() {
  if (problem.value) return
  busy.value = true
  const result = await admin.attempt(() => adminApi.deploy({
    audience: form.audience,
    audienceId: form.target?.id,
    region: form.audience === 'REGION' ? props.shapes.region : undefined,
    place: form.place,
    point: form.place === 'POINT' ? props.shapes.point : undefined,
    area: form.place === 'AREA' ? props.shapes.area : undefined,
    template: form.source === 'template' ? form.template : undefined,
    custom: form.source === 'custom' ? custom.value : undefined,
    count: isGlobal.value ? 1 : form.count,
    scale: isGlobal.value ? form.scale : 0,
    bonus: form.bonus,
    special: form.special,
    notice: form.notice.trim() || undefined,
    asCall: canCall.value && form.asCall,
    activeOnly: isBroad.value && form.activeOnly,
    staging: stagingHours.value ? props.shapes.staging : undefined,
    at: form.planned ? new Date(form.at).toISOString() : undefined,
  }))
  busy.value = false
  if (!result) return
  game.toast(form.planned ? 'Einsatz geplant' : isGlobal.value ? 'Globale Großschadenslage gestartet' : `Einsatz gesendet, Empfänger: ${formatNumber(result.recipients)}`, 'success')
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
          <option value="ALLIANCE">Ein Verbund (Großlage)</option>
          <option value="REGION">Spieler in einer Region</option>
          <option value="ALL">Alle Spieler, jeder für sich</option>
          <option value="GLOBAL">Alle gemeinsam (globale Großschadenslage)</option>
        </select>
      </label>
      <TargetSearch v-if="form.audience === 'PLAYER'" key="players" v-model="form.target" kind="players" label="Spieler" />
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
      <label v-if="!isGlobal" class="field">Anzahl{{ isBroad ? ' je Spieler' : '' }} <input v-model.number="form.count" class="input" type="number" min="1" max="200" required /></label>
    </div>
    <div v-if="form.place === 'POINT'" class="actions">
      <button type="button" class="btn btn-small" :aria-pressed="drawing === 'point'" @click="drawing = 'point'">{{ shapes.point ? 'Punkt ändern' : 'Punkt setzen' }}</button>
      <span class="muted">{{ shapes.point ? `${shapes.point.lat.toFixed(4)}, ${shapes.point.lon.toFixed(4)}` : 'Klicke auf die Karte' }}</span>
    </div>
    <div v-else-if="form.place === 'AREA'" class="actions">
      <button type="button" class="btn btn-small" :aria-pressed="drawing === 'area'" @click="drawing = 'area'">Gebiet zeichnen ({{ shapes.area.length }} Punkte)</button>
      <button type="button" class="btn btn-small" :disabled="!shapes.area.length" @click="emit('reset', 'area')">Gebiet leeren</button>
    </div>

    <div v-if="stagingHours" class="field">
      <span>Bereitstellungsraum für alle Spieler</span>
      <div class="actions">
        <button type="button" class="btn btn-small" :aria-pressed="drawing === 'staging'" @click="drawing = 'staging'">{{ shapes.staging ? 'Ort ändern' : 'Ort setzen' }}</button>
        <span class="muted">{{ shapes.staging ? `${shapes.staging.lat.toFixed(4)}, ${shapes.staging.lon.toFixed(4)}` : 'Klicke auf die Karte, am besten in der Nähe des Einsatzortes' }}</span>
      </div>
      <small>Er öffnet {{ stagingHours }} Stunden vor Beginn, nimmt Fahrzeuge aus ganz Deutschland auf und verschwindet mit dem Ende der Lage.</small>
    </div>

    <div class="actions" role="group" aria-label="Art des Einsatzes">
      <label class="check"><input v-model="form.source" type="radio" value="template" /> Vorlage</label>
      <label class="check"><input v-model="form.source" type="radio" value="custom" /> Frei definiert</label>
    </div>
    <label v-if="form.source === 'template'" class="field">Vorlage
      <select v-model="form.template" class="input"><option v-for="t in templates" :key="t.key" :value="t.key">{{ t.keyword }}</option></select>
      <small v-if="chosen">{{ formatNumber(chosen.credits) }} Credits</small>
    </label>
    <MissionForm v-else v-model="custom" single :major="isMajor" />

    <div class="fields">
      <label class="field">Sonderbelohnung <input v-model.number="form.bonus" class="input" type="number" min="0" max="10000000" required /></label>
      <label class="field">Kennzeichnung <select v-model="form.special" class="input"><option value="ADMIN">Admin-Einsatz</option><option value="EVENT">Event</option></select></label>
      <label class="field full">Hinweis als Banner mit Ton (optional) <input v-model="form.notice" class="input" maxlength="200" /></label>
      <label v-if="canCall" class="check"><input v-model="form.asCall" type="checkbox" /> Als Notruf, den der Spieler erst abfragen muss</label>
      <label class="check"><input v-model="form.planned" type="checkbox" :disabled="!!stagingHours" /> Später starten</label>
      <label v-if="form.planned" class="field">Startzeit <input v-model="form.at" class="input" type="datetime-local" required /></label>
    </div>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !!problem">{{ form.planned ? 'Einplanen' : 'Einsatz senden' }}</button>
      <span class="muted" role="status">{{ problem }}</span>
    </div>
  </form>
</template>
