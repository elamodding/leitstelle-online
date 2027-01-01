<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock, formatDateTime, formatNumber, formatSpan } from '@/lib/format'
import { between, offset, response, timeline } from '@/lib/missionRecord'
import type { MissionRecord, MissionRecordDetail } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import OrgIcon from './OrgIcon.vue'
import UiIcon from './UiIcon.vue'

/** Einsatzberichte: Liste der beendeten Einsätze und der Ablauf eines einzelnen. */
const props = defineProps<{ start?: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const PAGE = 30
const records = ref<MissionRecord[]>()
const more = ref(false)
const loading = ref(false)
const open = ref(props.start)
const detail = ref<MissionRecordDetail>()
const failed = ref(false)

async function load() {
  loading.value = true
  const next = await game.attempt(() => api.missionRecords(records.value?.at(-1)?.finishedAt))
  loading.value = false
  failed.value = !next
  if (!next) return
  records.value = [...(records.value ?? []), ...next]
  more.value = next.length === PAGE
}
async function show(id: number | undefined) {
  detail.value = undefined
  failed.value = false
  if (id === undefined) {
    if (!records.value) await load()
    return
  }
  const result = await game.attempt(() => api.missionRecord(id))
  if (open.value !== id) return
  detail.value = result
  failed.value = !result
}
watch(open, show, { immediate: true })

const steps = computed(() => (detail.value ? timeline(detail.value) : []))
const arrival = computed(() => detail.value && response(detail.value))
const people = computed(() => detail.value && [
  detail.value.patients && `${detail.value.patients} ${detail.value.patients === 1 ? 'Patient' : 'Patienten'}`,
  detail.value.prisoners && `${detail.value.prisoners} ${detail.value.prisoners === 1 ? 'Festnahme' : 'Festnahmen'}`,
].filter(Boolean).join(', '))
const typeName = (id: number) => game.vehicleType.get(id)?.shortName ?? ''
</script>

<template>
  <BaseDialog title="Einsatzberichte" @close="emit('close')">
    <template v-if="open !== undefined">
      <button class="btn btn-small back" @click="open = undefined"><UiIcon name="left" :size="16" /> Alle Einsatzberichte</button>
      <article v-if="detail">
        <header class="head">
          <OrgIcon :org="detail.mission.org" :size="30" />
          <div><h3>{{ detail.mission.keyword }}</h3><p class="muted">{{ detail.mission.address }} · {{ formatDateTime(detail.mission.createdAt) }} Uhr</p></div>
        </header>
        <dl class="tiles">
          <div :class="detail.measured && arrival && (arrival.inTime ? 'good' : 'late')">
            <dt>Erstes Fahrzeug nach</dt><dd>{{ arrival ? formatSpan(arrival.seconds) : '–' }}</dd>
            <small v-if="!detail.measured">zählt nicht für die Hilfsfrist</small>
            <small v-else-if="arrival">{{ arrival.inTime ? 'Hilfsfrist eingehalten' : 'Hilfsfrist überschritten' }} ({{ detail.limitMinutes }}&nbsp;Min.)</small>
            <small v-else>niemand kam an</small>
          </div>
          <div><dt>Gesamte Dauer</dt><dd>{{ between(detail.mission.createdAt, detail.mission.finishedAt) }}</dd><small v-if="detail.startedAt">davon Arbeit: {{ between(detail.startedAt, detail.mission.finishedAt) }}</small></div>
          <div><dt>Fahrzeuge</dt><dd>{{ detail.units.length }}</dd><small>{{ people || 'keine Verletzten' }}</small></div>
          <div><dt>Dein Verdienst</dt><dd>{{ formatNumber(detail.mission.credits) }}</dd><small>Credits samt Transporten</small></div>
        </dl>
        <h4>Ablauf</h4>
        <ol>
          <li v-for="(s, i) in steps" :key="i" :class="s.kind">
            <time :datetime="s.at">{{ formatClock(s.at) }}<small>{{ offset(detail.mission.createdAt, s.at) }}</small></time>
            <div><b>{{ s.title }}</b><p v-if="s.text">{{ s.text }}</p></div>
          </li>
        </ol>
        <template v-if="detail.units.length">
          <h4>Fahrzeuge</h4>
          <div class="scroll">
            <table class="table">
              <thead><tr><th>Fahrzeug</th><th>Alarm</th><th>Ausgerückt nach</th><th>Anfahrt</th><th>Vor Ort</th></tr></thead>
              <tbody>
                <tr v-for="u in detail.units" :key="u.vehicleId">
                  <td>{{ u.callsign }} <span class="muted">{{ typeName(u.typeId) }}{{ u.owner ? ` · ${u.owner}` : '' }}</span></td>
                  <td>{{ formatClock(u.alarmedAt) }}</td>
                  <td>{{ between(u.alarmedAt, u.departedAt) }}</td>
                  <td>{{ u.arrivedAt ? between(u.departedAt, u.arrivedAt) : 'nicht angekommen' }}</td>
                  <td>{{ between(u.arrivedAt, u.releasedAt) }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <p class="muted">Bei Einsätzen aus der Zeit vor Version 0.136.0 fehlt, wann die Fahrzeuge ausgerückt sind.</p>
        </template>
      </article>
      <p v-else class="empty">{{ failed ? 'Dieser Bericht ist nicht verfügbar.' : 'Wird geladen …' }}</p>
    </template>
    <template v-else>
      <p class="muted hint">Alle Einsätze, die beendet sind und an denen du beteiligt warst, der neueste zuerst.</p>
      <ul v-if="records?.length">
        <li v-for="r in records" :key="r.id">
          <button @click="open = r.id">
            <OrgIcon :org="r.org" :size="24" />
            <span><b>{{ r.keyword }}</b><small>{{ r.address }}</small></span>
            <span class="when"><small>{{ formatDateTime(r.finishedAt) }}</small><small v-if="r.success">{{ r.credits > 0 ? `+${formatNumber(r.credits)} Credits` : 'abgeschlossen' }}</small><small v-else class="bad">ohne Erfolg</small></span>
          </button>
        </li>
      </ul>
      <p v-else class="empty">{{ records ? 'Noch kein Einsatz beendet.' : failed ? 'Die Berichte sind gerade nicht erreichbar.' : 'Wird geladen …' }}</p>
      <button v-if="more || (failed && !loading)" class="btn more" :disabled="loading" @click="load">{{ failed ? 'Erneut versuchen' : 'Ältere zeigen' }}</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.back { display: inline-flex; align-items: center; gap: 6px; margin: 12px 14px 0; }
article { display: grid; grid-template-columns: minmax(0, 1fr); gap: 12px; padding: 12px 14px 16px; }
h3, h4, p { margin: 0; }
h3 { font-size: 21px; }
h4 { padding-top: 6px; font-size: 16px; }
.head { display: flex; align-items: center; gap: 12px; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 8px; margin: 0; }
.tiles div { display: grid; gap: 2px; align-content: start; padding: 10px 12px; background: var(--surface-2); border-top: 3px solid var(--border); border-radius: var(--radius); }
.tiles .good { border-top-color: #69db7c; }
.tiles .late { border-top-color: #d95926; }
dt, small { color: var(--text-muted); font-size: 13px; }
dd { margin: 0; font: 600 21px var(--font-head); }
ol { margin: 0; padding: 0; list-style: none; }
ol li { display: grid; grid-template-columns: 64px minmax(0, 1fr); gap: 26px; padding-bottom: 14px; position: relative; }
ol li::before { content: ''; position: absolute; left: 76px; top: 18px; bottom: -4px; width: 2px; background: var(--line); }
ol li:last-child::before { display: none; }
ol li::after { content: ''; position: absolute; left: 71px; top: 5px; width: 12px; height: 12px; border: 2px solid var(--text-muted); border-radius: 50%; background: var(--surface-1); }
ol .call::after, ol .alarm::after { border-color: var(--brand-red); }
ol .alarm::after { background: var(--brand-red); }
ol .arrive::after, ol .end::after { border-color: #69db7c; background: #69db7c; }
ol .report::after { border-color: #ffb86b; background: #ffb86b; }
time { display: grid; align-content: start; justify-items: end; font-variant-numeric: tabular-nums; }
ol p { overflow-wrap: anywhere; color: var(--text-muted); }
.scroll { overflow-x: auto; }
.scroll td:not(:first-child) { white-space: nowrap; }
.scroll td:first-child { min-width: 150px; }
.hint { padding: 12px 14px 4px; }
ul { display: grid; gap: 6px; margin: 8px 14px 14px; padding: 0; list-style: none; }
ul button { display: grid; grid-template-columns: 26px minmax(0, 1fr) auto; gap: 10px; align-items: center; width: 100%; padding: 9px 12px; background: var(--surface-2); border: 1px solid transparent; border-radius: var(--radius); color: inherit; text-align: left; }
ul button:hover, ul button:focus-visible { border-color: var(--brand-red); }
ul span { display: grid; gap: 2px; min-width: 0; }
.when { justify-items: end; font-variant-numeric: tabular-nums; }
.bad { color: #ffb86b; }
.more { display: block; margin: 0 auto 14px; }
@media (max-width: 480px) { ul button { grid-template-columns: 26px minmax(0, 1fr); } .when { grid-column: 2; display: flex; gap: 10px; } }
</style>
