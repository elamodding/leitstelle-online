<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatNumber, formatSpan } from '@/lib/format'
import type { BuildingType, StationDraft } from '@/lib/types'

/** Was der Plan baut und kauft, was nicht geht und was es zusammen kostet. */
const props = defineProps<{ type: BuildingType; draft: StationDraft; extra?: string[] }>()
const emit = defineEmits<{ drop: [key: string] }>()
const game = useGame()
const extensions = computed(() => props.draft.extensions.flatMap((key) => props.type.extensions.find((e) => e.key === key) ?? []))
const nameOf = (key: string) => [...game.vehicleTypes, ...game.equipmentTypes].find((t) => t.key === key)?.shortName ?? props.type.extensions.find((e) => e.key === key)?.name ?? key
const trainings = computed(() => props.draft.trainings.map((t) => game.trainings.find((x) => x.key === t.key)?.name ?? t.key))
const levels = computed(() => {
  const l = props.type.capacity.levels
  return l ? Array.from({ length: props.draft.level }, (_, i) => game.levelPrice(l, i + 1)).reduce((a, b) => a + b, 0) : 0
})
</script>

<template>
  <div class="summary">
    <section>
      <h3>Ausbauten, die dafür nötig sind</h3>
      <ul v-if="extensions.length || draft.level" class="works">
        <li v-if="draft.level"><span>Ausbaustufe {{ draft.level }} <small class="muted">{{ draft.level }} Stellplätze mehr</small></span><span>{{ formatNumber(levels) }}</span></li>
        <li v-for="e in extensions" :key="e.key"><span>{{ e.name }} <button v-if="extra?.includes(e.key)" class="btn btn-small btn-quiet" type="button" @click="emit('drop', e.key)">Weglassen</button></span><span>{{ formatNumber(game.extensionPrice(e)) }}</span></li>
      </ul>
      <p v-else class="muted">Keine, alles passt in das Gebäude, wie es ist.</p>
    </section>
    <p v-if="draft.notice" class="notice" role="alert">{{ draft.notice }}</p>
    <section v-if="draft.dropped.length" class="dropped">
      <h3>Das geht nicht mit</h3>
      <ul><li v-for="d in draft.dropped" :key="d.key"><strong>{{ d.count > 1 ? `${d.count} × ` : '' }}{{ nameOf(d.key) }}</strong> {{ d.reason }}</li></ul>
    </section>
    <section>
      <h3>Kosten und Dauer</h3>
      <dl>
        <div><dt>Gebäude, sofort fällig</dt><dd>{{ formatNumber(draft.first) }}</dd></div>
        <div><dt>Ausbauten, nach und nach</dt><dd>{{ formatNumber(draft.works) }}</dd></div>
        <div><dt>Fahrzeuge und Ausrüstung, nach und nach</dt><dd>{{ formatNumber(draft.goods) }}</dd></div>
        <div class="total"><dt>Zusammen</dt><dd>{{ formatNumber(draft.first + draft.works + draft.goods) }} Credits</dd></div>
        <div><dt>Bauzeit ohne Booster</dt><dd>mindestens {{ formatSpan(draft.minutes * 60) }}</dd></div>
      </dl>
      <p v-if="trainings.length" class="muted">Für manche dieser Fahrzeuge braucht dein Personal Lehrgänge: {{ trainings.join(', ') }}. Die startest du selbst in den Schulen.</p>
    </section>
  </div>
</template>

<style scoped>
.summary { display: grid; gap: 16px; }
h3 { margin: 0 0 6px; font-size: 16px; }
ul, dl { margin: 0; padding: 0; list-style: none; }
.works li, dl div { display: flex; justify-content: space-between; gap: 14px; padding: 4px 0; border-bottom: 1px solid var(--line); }
.works li > :last-child, dd { margin: 0; font-variant-numeric: tabular-nums; white-space: nowrap; }
.total { font-weight: 700; }
.dropped ul { display: grid; gap: 6px; }
.dropped li { padding: 6px 10px; background: var(--surface-2); border-left: 3px solid var(--fms-3); }
p { margin: 8px 0 0; }
.notice { margin: 0; padding: 8px 10px; background: var(--surface-2); border-left: 3px solid var(--fms-3); }
</style>
