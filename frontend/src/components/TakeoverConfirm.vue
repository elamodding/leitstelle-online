<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { marksText, namedIn, takeover, wishOf } from '@/lib/takeover'
import type { StationDraft } from '@/lib/types'
import { useBlueprints, useSites } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import TakeoverSummary from './TakeoverSummary.vue'

/** Letzter Schritt: Der Bauplatz steht fest, jetzt wird bestätigt. */
const props = defineProps<{ position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const blueprints = useBlueprints()
const sites = useSites()
/** Vorgeplante Wache, die hier gebaut wird. */
const site = game.placing?.kind === 'takeover' ? game.placing.site?.id : undefined
const full = computed(() => (blueprints.data?.length ?? 0) >= game.limits.blueprints)
const type = computed(() => (game.placing?.kind === 'takeover' ? game.placing.type : undefined))
const name = ref(takeover.value?.name || type.value?.name || '')
const keep = ref(takeover.value?.keep ?? 0)
const draft = ref<StationDraft>()
const busy = ref(false)
const nameOf = (key: string) => [...game.vehicleTypes, ...game.equipmentTypes].find((t) => t.key === key)?.shortName ?? key
/** Behälter und Anhänger haben keinen Dienst, und was am Bauplatz wegfällt, wird auch nicht eingestellt. */
const marks = computed(() => {
  if (!takeover.value || !draft.value) return ''
  const planned = new Set(draft.value.items.map((i) => i.key))
  return marksText({ ...wishOf(takeover.value), items: wishOf(takeover.value).items.filter((i) => planned.has(i.key) && game.vehicleTypes.some((t) => t.key === i.key)) }, nameOf)
})
const vehicleKeys = computed(() => new Set(game.vehicleTypes.map((t) => t.key)))
const named = computed(() => {
  const planned = new Map(draft.value?.items.map((i) => [i.key, i.count]))
  return takeover.value ? namedIn(wishOf(takeover.value), (key) => planned.get(key) ?? 0).filter((n) => vehicleKeys.value.has(n.key)) : []
})
const wish = () => ({ ...wishOf(takeover.value!), lat: props.position.lat, lon: props.position.lon })

// Am Bauplatz kann ein Ausbau wegfallen, etwa eine Wasserrettung ohne Gewässer.
onMounted(async () => {
  draft.value = (await game.attempt(() => api.draftStation(wish()))) || undefined
  if (!draft.value) emit('close')
})
const missing = computed(() => (draft.value ? draft.value.first + draft.value.works + draft.value.goods - game.funds : 0))

function back() {
  game.placing = null
  game.dialog = { kind: 'takeover' }
}
async function preplan() {
  busy.value = true
  const done = await sites.change(() => api.planBlueprint(name.value.trim(), Math.max(0, Math.round(keep.value || 0)), wish(), site))
  busy.value = false
  if (!done) return
  takeover.value = undefined
  game.placing = null
  game.toast(site ? 'Vorgeplante Wache geändert' : 'Wache vorgeplant. Du findest sie auf der Karte und unter „Bauen“ bei „Vorgeplant“.', 'success')
  emit('close')
}
async function start() {
  busy.value = true
  const building = await game.attempt(() => api.startBlueprint(name.value.trim(), Math.max(0, Math.round(keep.value || 0)), wish()))
  busy.value = false
  if (!building) return
  takeover.value = undefined
  game.apply({ type: 'building.updated', at: '', data: building })
  blueprints.renew()
  if (site) void sites.change(() => api.removeSite(site))
  game.placing = null
  game.focusOn(building.lat, building.lon, 13)
  game.dialog = { kind: 'building', id: building.id }
  emit('close')
}
</script>

<template>
  <BaseDialog v-if="type" :title="`${type.name} nach echtem Vorbild bauen`" @close="emit('close')">
    <form id="takeover-start" class="body" @submit.prevent="start">
      <label>Name des Gebäudes <input v-model="name" class="input" maxlength="60" required /></label>
      <template v-if="draft">
        <section>
          <h3>Fahrzeuge und Ausrüstung</h3>
          <p>{{ draft.items.map((i) => `${i.count > 1 ? `${i.count} × ` : ''}${nameOf(i.key)}`).join(', ') }}</p>
          <p v-if="marks" class="muted">{{ marks }}. Das stellt der Plan nach dem Kauf von selbst ein.</p>
          <details v-if="named.length" class="signs">
            <summary>{{ named.length === 1 ? 'Ein Fahrzeug bekommt' : `${named.length} Fahrzeuge bekommen` }} den Funkrufnamen aus deiner Liste</summary>
            <ul><li v-for="(n, i) in named" :key="i">{{ n.callsign }} <span class="muted">{{ nameOf(n.key) }}</span></li></ul>
          </details>
          <p v-if="draft.taken?.length" class="note">Diese Funkrufnamen gibt es im Spiel schon, beim THW ist jeder einmalig: {{ draft.taken.join(', ') }}. Die Fahrzeuge bekommen stattdessen einen freien. Willst du andere, gehe zurück zum Vergleich.</p>
        </section>
        <TakeoverSummary :type="type" :draft="draft" />
        <p>Jetzt bezahlst du nur das Gebäude. Alles Weitere kauft und baut der Plan von selbst, einzeln und zum normalen Preis, auch wenn du nicht spielst. Fehlen Credits, wartet er. Du kannst ihn jederzeit anhalten oder abbrechen, Gebautes bleibt.</p>
        <p v-if="missing > 0" class="muted">Für den ganzen Plan fehlen dir heute noch {{ formatNumber(missing) }} Credits.</p>
        <p v-if="full" class="note" role="status">Es laufen schon {{ game.limits.blueprints }} Baupläne, mehr gehen nicht zugleich. Plane die Wache jetzt vor, dann bleibt die ganze Liste erhalten, und du baust sie mit einem Klick, sobald ein Bauplan fertig ist.</p>
        <label>So viele Credits sollen immer übrig bleiben <input v-model.number="keep" class="input" type="number" min="0" step="1000" /></label>
      </template>
      <p v-else class="muted" role="status">Der Bauplatz wird geprüft …</p>
    </form>
    <template #footer>
      <button class="btn" @click="back">Zurück zum Vergleich</button>
      <button v-if="sites.available" class="btn" :class="{ 'btn-primary': full }" title="Kostet nichts. Du baust später." :disabled="busy || !draft || !name.trim()" @click="preplan">{{ site ? 'Vorplanung speichern' : 'Nur vorplanen' }}</button>
      <button class="btn" :class="{ 'btn-primary': !full }" form="takeover-start" :disabled="busy || !draft || !name.trim() || draft.first > game.funds || full">{{ draft?.first ? `Für ${formatNumber(draft.first)} Credits beginnen` : 'Bauplan beginnen' }}</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 16px; padding: 16px; }
.body p { margin: 0; }
h3 { margin: 0 0 6px; font-size: 16px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; }
.signs { margin-top: 6px; }
.signs summary { cursor: pointer; }
.signs ul { display: grid; gap: 2px; margin: 6px 0 0; padding-left: 18px; }
.note { padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--accent); }
</style>
