<script setup lang="ts">
import type { ClinicPart, Station } from '@/lib/types'
import NumberField from './NumberField.vue'

/** Beitrag zum Klinikbetrieb. Ohne Angaben fehlt der ganze Abschnitt im Eintrag. */
const LABELS: Record<Exclude<Station, 'WARD'>, string> = {
  EMERGENCY: 'Plätze Notaufnahme', SHOCK: 'Schockräume', IMAGING: 'Plätze Bildgebung', THEATRE: 'OP-Säle', CATH: 'Herzkatheterlabore', INTENSIVE: 'Intensivplätze',
  STROKE: 'Plätze Stroke Unit', DELIVERY: 'Kreißsäle', THERAPY: 'Therapieräume', ENDOSCOPY: 'Plätze Endoskopie', DIALYSIS: 'Dialyseplätze', INFUSION: 'Plätze Infusionsambulanz',
  BURN: 'Betten für Brandverletzte', ISOLATION: 'Isolierzimmer', REHAB: 'Rehaplätze',
}
const model = defineModel<ClinicPart | undefined>()

function set(change: Partial<ClinicPart>) {
  const next = Object.fromEntries(Object.entries({ ...model.value, ...change }).filter(([, v]) => (typeof v === 'object' ? Object.keys(v).length : v))) as ClinicPart
  model.value = Object.keys(next).length ? next : undefined
}
const place = (key: string, value?: number) => set({ stations: Object.fromEntries(Object.entries({ ...model.value?.stations, [key]: value }).filter(([, v]) => v)) })
</script>

<template>
  <fieldset class="fields full">
    <legend>Klinikbetrieb</legend>
    <NumberField v-for="(label, key) in LABELS" :key="key" :model-value="model?.stations?.[key]" :label="label" :min="0" :max="100" @update:model-value="place(key, $event)" />
    <NumberField :model-value="model?.ambulances" label="Krankenwagen für Verlegungen" :min="0" :max="20" @update:model-value="set({ ambulances: $event })" />
    <NumberField :model-value="model?.speed" label="Behandlung schneller in Prozent" :min="0" :max="50" @update:model-value="set({ speed: $event })" />
    <NumberField :model-value="model?.walkIns" label="Mehr Patienten von selbst in Prozent" :min="0" :max="500" @update:model-value="set({ walkIns: $event })" />
    <NumberField :model-value="model?.income" label="Mehr Credits für sie und die Reha in Prozent" :min="0" :max="50" @update:model-value="set({ income: $event })" />
  </fieldset>
</template>
