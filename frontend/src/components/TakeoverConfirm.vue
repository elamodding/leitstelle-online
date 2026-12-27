<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { takeover, wishOf } from '@/lib/takeover'
import type { StationDraft } from '@/lib/types'
import { useBlueprints } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import TakeoverSummary from './TakeoverSummary.vue'

/** Letzter Schritt: Der Bauplatz steht fest, jetzt wird bestätigt. */
const props = defineProps<{ position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const blueprints = useBlueprints()
const type = computed(() => (game.placing?.kind === 'takeover' ? game.placing.type : undefined))
const name = ref(takeover.value?.name || type.value?.name || '')
const keep = ref(takeover.value?.keep ?? 0)
const draft = ref<StationDraft>()
const busy = ref(false)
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
async function start() {
  busy.value = true
  const building = await game.attempt(() => api.startBlueprint(name.value.trim(), Math.max(0, Math.round(keep.value || 0)), wish()))
  busy.value = false
  if (!building) return
  takeover.value = undefined
  game.apply({ type: 'building.updated', at: '', data: building })
  blueprints.renew()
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
          <p>{{ draft.items.map((i) => `${i.count > 1 ? `${i.count} × ` : ''}${[...game.vehicleTypes, ...game.equipmentTypes].find((t) => t.key === i.key)?.shortName ?? i.key}`).join(', ') }}</p>
        </section>
        <TakeoverSummary :type="type" :draft="draft" />
        <p>Jetzt bezahlst du nur das Gebäude. Alles Weitere kauft und baut der Plan von selbst, einzeln und zum normalen Preis, auch wenn du nicht spielst. Fehlen Credits, wartet er. Du kannst ihn jederzeit anhalten oder abbrechen, Gebautes bleibt.</p>
        <p v-if="missing > 0" class="muted">Für den ganzen Plan fehlen dir heute noch {{ formatNumber(missing) }} Credits.</p>
        <label>So viele Credits sollen immer übrig bleiben <input v-model.number="keep" class="input" type="number" min="0" step="1000" /></label>
      </template>
      <p v-else class="muted" role="status">Der Bauplatz wird geprüft …</p>
    </form>
    <template #footer>
      <button class="btn" @click="back">Zurück zum Vergleich</button>
      <button class="btn btn-primary" form="takeover-start" :disabled="busy || !draft || !name.trim() || draft.first > game.funds">{{ draft?.first ? `Für ${formatNumber(draft.first)} Credits beginnen` : 'Bauplan beginnen' }}</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 16px; padding: 16px; }
.body p { margin: 0; }
h3 { margin: 0 0 6px; font-size: 16px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; }
</style>
