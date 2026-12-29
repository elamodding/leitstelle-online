<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { blockedBy } from '@/lib/build'
import { isUnfinished } from '@/lib/construction'
import { formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import { dutyText } from '@/lib/duty'
import { choicesFor, doubled, fromReading, isLink, MAX_CALLSIGN, MAX_ITEMS, newLine, takeover, totalOf, wishOf, type CompareLine } from '@/lib/takeover'
import type { Org, StationDraft } from '@/lib/types'
import { staffingNames } from '@/lib/volunteers'
import BaseDialog from './BaseDialog.vue'
import DutyFields from './DutyFields.vue'
import TakeoverReport from './TakeoverReport.vue'
import TakeoverSummary from './TakeoverSummary.vue'
import UiIcon from './UiIcon.vue'

/** Echte Wache übernehmen: Liste einfügen, vergleichen, dann den Bauplatz wählen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const text = ref(takeover.value?.text ?? '')
const busy = ref(false)
const plan = takeover

const link = computed(() => isLink(text.value))

async function read(type?: string) {
  busy.value = true
  const source = type ? plan.value!.text : text.value
  const reading = await game.attempt(() => api.readStation(source, type))
  busy.value = false
  if (reading) plan.value = fromReading(source, reading, type ? plan.value : undefined)
}

const stations = computed(() => (Object.keys(ORG_NAMES) as Org[]).map((org) => ({
  name: ORG_NAMES[org], types: game.buildingTypes.filter((t) => t.active && t.org === org && t.baseSlots > 0 && t.capacity.owner !== 'ALLIANCE'),
})).filter((g) => g.types.length))
const type = computed(() => game.buildingTypes.find((t) => t.key === plan.value?.type))
const choices = computed(() => (type.value ? choicesFor(type.value, game.vehicleTypes, game.equipmentTypes) : []))
const kinds = computed(() => type.value?.extensions.filter((e) => e.atBuild) ?? [])
const names = computed(() => staffingNames(type.value?.org))
const own = computed(() => [...game.buildings.values()].filter((b) => !b.allianceId && b.userId === game.me?.id).map((b) => ({ typeId: b.typeId, finished: !isUnfinished(b) })))
const blocked = computed(() => (type.value ? blockedBy(type.value, own.value, game.buildingTypes) : ''))

const wish = computed(() => (plan.value ? wishOf(plan.value) : undefined))
const total = computed(() => (wish.value ? totalOf(wish.value) : 0))
const open = computed(() => plan.value?.lines.filter((l) => l.text && !l.key).length ?? 0)
const unsure = computed(() => plan.value?.lines.filter((l) => l.key && !l.sure).length ?? 0)

const draft = ref<StationDraft>()
const problem = ref('')
let latest = 0
let timer: ReturnType<typeof setTimeout> | undefined
watch(wish, (w, _, stop) => {
  clearTimeout(timer)
  const id = ++latest
  if (!w || total.value > MAX_ITEMS) {
    draft.value = undefined
    return
  }
  timer = setTimeout(async () => {
    try {
      const result = await api.draftStation(w)
      if (id === latest) {
        draft.value = result
        problem.value = ''
      }
    } catch (e) {
      if (id !== latest) return
      draft.value = undefined
      problem.value = e instanceof Error ? e.message : 'Der Plan lässt sich gerade nicht berechnen.'
    }
  }, 400)
  stop(() => clearTimeout(timer))
}, { immediate: true })

/** Dienstzeit und Reserve gibt es nur für Fahrzeuge, nicht für Anhänger und Behälter. */
const isVehicle = (key: string) => game.vehicleTypes.some((t) => t.key === key)
const pieces = (l: CompareLine) => Math.max(0, Math.min(MAX_ITEMS, Math.round(l.count) || 0))
function callSign(l: CompareLine, i: number, value: string) {
  const signs = [...(l.callsigns ?? [])]
  signs[i] = value
  l.callsigns = Array.from(signs, (s) => s ?? '')
}
/** Nur Fahrzeuge haben einen Funkrufnamen. */
const twice = computed(() => (wish.value ? doubled({ ...wish.value, items: wish.value.items.filter((i) => isVehicle(i.key)) }) : new Set<string>()))
const taken = computed(() => new Set(draft.value?.taken ?? []))
function signNote(l: CompareLine, i: number) {
  const sign = l.callsigns?.[i]?.trim() ?? ''
  if (!sign) return ''
  if (taken.value.has(sign)) return 'Gibt es im Spiel schon. Beim THW ist jeder Funkrufname einmalig, sonst vergibt das Spiel einen freien.'
  if (!twice.value.has(sign)) return ''
  return /^heros /i.test(sign) ? 'Steht hier mehrmals. Beim THW ist jeder Funkrufname einmalig, nur eins der Fahrzeuge bekommt ihn.' : 'Steht hier mehrmals.'
}
const service = (l: CompareLine) => [l.duty?.days.length ? dutyText(l.duty) : 'rund um die Uhr', l.reserve && 'Reserve'].filter(Boolean).join(', ')

/** Weitere Ausbauten, die zu keinem Fahrzeug gehören. */
const further = computed(() => type.value?.extensions.filter((e) => !e.atBuild && !draft.value?.extensions.includes(e.key)) ?? [])
function addExtension(event: Event) {
  const select = event.target as HTMLSelectElement
  if (plan.value && select.value) plan.value.extensions = [...plan.value.extensions, select.value]
  select.value = ''
}
function restart() {
  text.value = plan.value?.text ?? ''
  plan.value = undefined
}
function showTicket() {
  emit('close')
  game.dialog = { kind: 'help', tab: 'tickets' }
}
function choosePlace() {
  if (!plan.value || !type.value) return
  emit('close')
  game.placing = { kind: 'takeover', name: plan.value.name || type.value.name, type: type.value, address: plan.value.address, site: plan.value.site }
}
</script>

<template>
  <BaseDialog title="Echte Wache übernehmen" wide @close="emit('close')">
    <form v-if="!plan" id="takeover" class="body" @submit.prevent="read()">
      <p>Füge die Fahrzeugliste einer echten Wache ein, zum Beispiel von ihrer Website oder aus einer Wachen-Datenbank: eine Zeile je Fahrzeug, Anhänger oder Abrollbehälter. Du kannst auch den Text der ganzen Seite kopieren. Stehen Funkrufnamen dabei wie „Florian Musterstadt 1/46-1 - HLF 20“, bekommen die Fahrzeuge genau diese Namen. Andere Angaben in der Zeile stören nicht. Mehrere gleiche gehen als „2x RTW“. Auch Dienstzeiten wie „(24 h)“ oder „(Mo–Fr 7–19 Uhr)“ und „(Reserve)“ werden übernommen. Steht „Reserve:“ als Überschrift da, gilt das für alles darunter.</p>
      <label>Fahrzeugliste
        <textarea v-model="text" class="input" rows="12" maxlength="40000" required placeholder="Freiwillige Feuerwehr Musterstadt&#10;Florian Musterstadt 1/11-1 - ELW 1&#10;Florian Musterstadt 1/46-1 - HLF 20&#10;DLK 23/12&#10;2x LF 10&#10;WLF&#10;AB-Atemschutz" />
      </label>
      <p v-if="link" class="check" role="alert">Ein Link allein genügt nicht, das Spiel darf fremde Seiten nicht abrufen. Öffne die Seite, markiere alles, kopiere es und füge den Text hier ein.</p>
      <p class="muted">Danach vergleichst du in Ruhe, ob alles richtig erkannt wurde. Gebaut wird erst, wenn du zum Schluss bestätigst.</p>
    </form>
    <div v-else class="body compare">
      <div class="left">
        <div class="head">
          <label>Name <input v-model="plan.name" class="input" maxlength="60" /></label>
          <label>Art des Gebäudes
            <select class="input" :value="plan.type" :disabled="busy" @change="read(($event.target as HTMLSelectElement).value)">
              <optgroup v-for="g in stations" :key="g.name" :label="g.name"><option v-for="t in g.types" :key="t.key" :value="t.key">{{ t.name }}</option></optgroup>
            </select>
          </label>
          <label v-if="type?.capacity.volunteerOption || kinds.length">Was für eine Wache ist es?
            <select v-model="plan.staffing" class="input">
              <option v-if="type?.capacity.volunteerOption" value="VOLUNTEER">{{ names.volunteer }}</option>
              <option value="PROFESSIONAL">{{ names.professional }}</option>
              <option v-for="k in kinds" :key="k.key" :value="k.key">{{ k.name }}, {{ formatNumber(game.extensionPrice(k)) }} Credits mehr</option>
            </select>
          </label>
        </div>
        <h3>Stimmt das so?</h3>
        <p v-if="open || unsure" class="check" role="status">
          <template v-if="open">{{ open === 1 ? 'Eine Zeile wurde' : `${open} Zeilen wurden` }} nicht erkannt. </template><template v-if="unsure">{{ unsure === 1 ? 'Eine Zeile ist' : `${unsure} Zeilen sind` }} nicht eindeutig. </template>Wähle dort selbst aus oder lass sie weg.
        </p>
        <ul class="lines">
          <li v-for="l in plan.lines" :key="l.id" :class="{ open: l.text && !l.key, unsure: l.key && !l.sure }">
            <span class="source">{{ l.text || 'Selbst ergänzt' }}<small v-if="l.text && !l.key">nicht erkannt</small><small v-else-if="l.key && !l.sure">bitte prüfen</small></span>
            <select v-model="l.key" class="input" :aria-label="`Fahrzeug für: ${l.text || 'eigene Zeile'}`" @change="l.sure = true">
              <option value="">Nicht übernehmen</option>
              <optgroup v-for="g in choices" :key="g.name" :label="g.name"><option v-for="t in g.types" :key="t.key" :value="t.key">{{ t.shortName }}{{ t.name !== t.shortName ? ` – ${t.name}` : '' }}</option></optgroup>
            </select>
            <input v-model.number="l.count" class="input count" type="number" min="1" :max="MAX_ITEMS" :disabled="!l.key" :aria-label="`Anzahl für: ${l.text || 'eigene Zeile'}`" />
            <button class="btn btn-small btn-quiet" type="button" :aria-label="`Zeile entfernen: ${l.text || 'eigene Zeile'}`" @click="plan.lines = plan.lines.filter((x) => x.id !== l.id)"><UiIcon name="close" :size="14" /></button>
            <div v-if="isVehicle(l.key)" class="service signs">
              <label v-for="i in pieces(l)" :key="i">{{ pieces(l) > 1 ? `Funkrufname ${i}` : 'Funkrufname' }}
                <input class="input" :value="l.callsigns?.[i - 1] ?? ''" :maxlength="MAX_CALLSIGN" placeholder="Vergibt das Spiel" autocomplete="off" @input="callSign(l, i - 1, ($event.target as HTMLInputElement).value)" />
                <small v-if="signNote(l, i - 1)">{{ signNote(l, i - 1) }}</small>
              </label>
            </div>
            <details v-if="isVehicle(l.key)" class="service">
              <summary>Dienst: {{ service(l) }}</summary>
              <DutyFields v-model="l.duty" />
              <label class="reserve"><input v-model="l.reserve" type="checkbox" /> Reserve: rückt nur aus, wenn du es selbst auswählst</label>
            </details>
            <small v-if="l.note && isVehicle(l.key)" class="service muted">{{ l.note }}</small>
          </li>
        </ul>
        <div class="more">
          <button class="btn btn-small" type="button" @click="plan.lines.push(newLine())">Fahrzeug ergänzen</button>
          <select v-if="further.length" class="input" aria-label="Weiteren Ausbau ergänzen" @change="addExtension"><option value="">Weiteren Ausbau ergänzen …</option><option v-for="e in further" :key="e.key" :value="e.key">{{ e.name }}, {{ formatNumber(game.extensionPrice(e)) }} Credits</option></select>
        </div>
      </div>
      <div class="right">
        <TakeoverReport v-if="type && game.has('tickets')" :type="type" @open="showTicket" />
        <TakeoverSummary v-if="draft && type" :type="type" :draft="draft" :extra="plan.extensions" @drop="(key) => (plan!.extensions = plan!.extensions.filter((e) => e !== key))" />
        <p v-else-if="total > MAX_ITEMS" class="check">Mehr als {{ MAX_ITEMS }} Fahrzeuge und Geräte gehen nicht in einen Plan.</p>
        <p v-else class="muted" role="status">{{ problem || 'Wird berechnet …' }}</p>
        <p v-if="blocked" class="check">{{ blocked }}</p>
      </div>
    </div>
    <template #footer>
      <button v-if="!plan" class="btn btn-primary" form="takeover" :disabled="busy || link || !text.trim()">Liste auswerten</button>
      <template v-else>
        <button class="btn" @click="restart">Andere Liste</button>
        <button class="btn btn-primary" :disabled="busy || !draft || !draft.items.length || !!blocked" @click="choosePlace">Bauplatz auf der Karte wählen</button>
      </template>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 14px; padding: 16px; }
.body p { margin: 0; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; }
textarea { width: 100%; resize: vertical; }
.compare { grid-template-columns: minmax(0, 3fr) minmax(0, 2fr); align-items: start; gap: 24px; }
.left { display: grid; gap: 12px; min-width: 0; }
/* Nie höher als das Fenster, sonst bliebe das Ende bis zum Schluss der Liste unter dem Rand. */
.right { position: sticky; top: 16px; display: grid; gap: 12px; max-height: calc(94vh - 170px); overflow-y: auto; }
@supports (height: 100dvh) { .right { max-height: calc(94dvh - 170px); } }
.head { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 12px; }
h3 { margin: 6px 0 0; font-size: 16px; }
.check { padding: 8px 10px; background: var(--surface-2); border-left: 3px solid var(--fms-3); }
.lines { display: grid; margin: 0; padding: 0; list-style: none; }
.lines li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) 66px auto; align-items: center; gap: 8px; padding: 7px 0 7px 8px; border-bottom: 1px solid var(--line); border-left: 3px solid transparent; }
.lines .open, .lines .unsure { border-left-color: var(--fms-3); }
.source { overflow-wrap: anywhere; }
.source small { display: block; color: var(--fms-3); }
.service { grid-column: 1 / -1; }
.signs { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 250px), 1fr)); gap: 6px 12px; }
.signs label { gap: 3px; align-content: start; color: var(--text-muted); font-size: 13px; font-weight: 400; }
/* Der Name soll sich vom Platzhalter abheben. */
.signs .input { color: var(--text); }
.signs small { color: var(--fms-3); }
.service summary { cursor: pointer; color: var(--text-muted); }
.service[open] summary { margin-bottom: 8px; }
.reserve { display: flex; align-items: center; gap: 6px; margin: 8px 0 4px; font-weight: 400; }
.count { text-align: right; }
.more { display: flex; flex-wrap: wrap; gap: 8px; }
.more .input { flex: 1 1 200px; }
@media (max-width: 800px) {
  .compare { grid-template-columns: minmax(0, 1fr); }
  .right { position: static; max-height: none; overflow: visible; }
  .lines li { grid-template-columns: minmax(0, 1fr) 66px auto; }
  .source { grid-column: 1 / -1; }
}
</style>
