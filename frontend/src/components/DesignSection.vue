<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { useGraphics } from '@/graphics'
import { api } from '@/lib/api'
import { imageUrl } from '@/lib/graphics'
import type { Building, BuildingType, StationDesign } from '@/lib/types'
import ImagePicker from './ImagePicker.vue'

/** Eigenes Symbol, Banner und Grafikpack einer einzelnen Wache. */
const props = defineProps<{ building: Building; type?: BuildingType }>()
const game = useGame()
const { overview, busy, usable, load, run } = useGraphics()
onMounted(load)
const design = computed<StationDesign>(() => overview.value?.stations.find((s) => s.buildingId === props.building.id) ?? { buildingId: props.building.id })
const picking = ref<'icon' | 'banner'>()
const save = (part: Partial<StationDesign>) => run(() => api.designStation({ ...design.value, ...part }))
async function picked(id: string) {
  const field = picking.value!
  picking.value = undefined
  await save({ [field]: id })
}
const shown = computed(() => ({
  icon: game.looks.icon(props.building.userId, props.building.id, props.type?.key),
  banner: game.looks.banner(props.building.userId, props.building.id, props.type?.key),
}))
/** Fahrzeuge dieser Wache, für die weder ihr Pack noch das des Kontos ein Bild hat. */
const plain = computed(() => [...new Set([...game.vehicles.values()].filter((v) => v.buildingId === props.building.id).map((v) => game.typeOf(v)))]
  .filter((t) => t && !game.looks.vehicle(props.building.userId, props.building.id, t.key)).map((t) => t!.shortName))
const hasPack = computed(() => !!(design.value.packId ?? overview.value?.packId))
const FIELDS = [
  { key: 'icon', label: 'Symbol auf der Karte', hint: 'Ersetzt das Zeichen dieser Wache auf der Karte.' },
  { key: 'banner', label: 'Banner', hint: 'Steht oben in diesem Fenster.' },
] as const
</script>

<template>
  <div class="design">
    <p v-if="overview?.blocked" role="status">Das Team hat das Gestalten für dein Konto gesperrt.</p>
    <template v-else-if="overview">
      <section v-for="f in FIELDS" :key="f.key">
        <h3>{{ f.label }}</h3>
        <img v-if="shown[f.key]" :class="f.key" :src="imageUrl(shown[f.key]!)" alt="" />
        <p class="muted">{{ design[f.key] ? f.hint : shown[f.key] ? 'Kommt gerade aus dem Grafikpack.' : f.hint }}</p>
        <div class="row">
          <button class="btn" :disabled="busy" @click="picking = f.key">{{ design[f.key] ? 'Anderes Bild' : 'Eigenes Bild' }}</button>
          <button v-if="design[f.key]" class="btn" :disabled="busy" @click="save({ [f.key]: null })">Entfernen</button>
        </div>
      </section>
      <section>
        <h3>Grafikpack</h3>
        <label>Fahrzeuge dieser Wache verwenden
          <select class="input" :value="design.packId ?? ''" :disabled="busy" @change="save({ packId: Number(($event.target as HTMLSelectElement).value) || null })">
            <option value="">dasselbe Pack wie das ganze Konto</option>
            <option v-for="p in usable" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
        </label>
        <p v-if="hasPack && plain.length" class="muted">Ohne Bild im Pack, deshalb mit der mitgelieferten Grafik: {{ plain.join(', ') }}</p>
        <button class="btn" @click="game.dialog = { kind: 'graphics' }">Grafikpacks öffnen</button>
      </section>
    </template>
    <ImagePicker v-if="picking" :kind="picking === 'icon' ? 'ICON' : 'BANNER'" :title="`${building.name}: ${picking === 'icon' ? 'Symbol' : 'Banner'}`" @close="picking = undefined" @pick="picked" />
  </div>
</template>

<style scoped>
.design { display: grid; gap: 24px; }
section { display: grid; justify-items: start; gap: 8px; }
.icon { width: 56px; height: 56px; object-fit: contain; }
.banner { width: min(520px, 100%); max-height: 140px; object-fit: cover; border-radius: var(--radius); }
.row { display: flex; gap: 6px; }
label { display: grid; gap: 5px; width: min(420px, 100%); }
</style>
