<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { describePreset, fitting, foldersOf, itemsFrom, textOn } from '@/lib/aao'
import { api } from '@/lib/api'
import { formatDuration } from '@/lib/format'
import type { AaoPreset, Mission, Vehicle } from '@/lib/types'
import UiIcon from './UiIcon.vue'

/** Was eine Vorlage gerade hergibt: `missing` Fahrzeuge fehlen, `last` ist die Fahrzeit des letzten in Sekunden. */
export interface AaoPreview {
  missing: number
  found: number
  last?: number
}

/** Vorlagen im Einsatzfenster. Ein Klick ergänzt die Auswahl, alarmiert wird danach wie gewohnt. */
const props = defineProps<{ mission: Mission; chosen: Vehicle[]; disabled: boolean; preview: (preset: AaoPreset) => AaoPreview | undefined }>()
const emit = defineEmits<{ choose: [preset: AaoPreset] }>()
const game = useGame()

const suited = computed(() => fitting(game.aao, props.mission))
const folders = computed(() => foldersOf(game.aao))
/** Leer steht für die passenden, `*` für alle, sonst der Name einer Gruppe mit `#` davor. */
const tab = ref('')
watch(() => props.mission.id, () => (tab.value = ''))
const current = computed(() => {
  if (tab.value === '*' || (tab.value && folders.value.includes(tab.value.slice(1)))) return tab.value
  return suited.value.length ? '' : '*'
})
const tabs = computed(() => [
  ...(suited.value.length ? [{ key: '', label: 'Passend' }] : []),
  { key: '*', label: 'Alle' },
  ...folders.value.map((f) => ({ key: `#${f}`, label: f })),
])
const shown = computed(() => (current.value === '' ? suited.value : current.value === '*' ? game.aao : game.aao.filter((p) => p.folder === current.value.slice(1)))
  .map((preset) => ({ preset, state: props.preview(preset) })))
const describe = (preset: AaoPreset, state?: AaoPreview) => [
  describePreset(preset.items, game.vehicleRoles, game.vehicleTypes, (id) => game.buildings.get(id)?.name),
  state?.missing ? `${state.missing} davon ${state.missing === 1 ? 'fehlt' : 'fehlen'} gerade` : '',
  state?.last !== undefined ? `alle da nach ${formatDuration(state.last)}` : '',
  preset.direct ? 'alarmiert sofort' : '',
].filter(Boolean).join(' · ')

/** Speichert die ausgewählten Fahrzeuge als neue Vorlage. */
const naming = ref(false)
const name = ref('')
const busy = ref(false)
watch(() => props.chosen.length, (count) => count || (naming.value = false))
async function save() {
  if (!name.value.trim() || busy.value) return
  busy.value = true
  const result = await game.attempt(() => api.saveAao(undefined, {
    name: name.value.trim(), color: '#c92a2a', items: itemsFrom(props.chosen, game.vehicleType), folder: '', words: [], orgs: [], fillUp: true, direct: false,
  }))
  busy.value = false
  if (!result) return
  game.apply({ type: 'aao.updated', at: '', data: result })
  game.toast(`Vorlage „${name.value.trim()}“ gespeichert. Taste und Stichworte stellst du unter „AAO“ ein.`)
  name.value = ''
  naming.value = false
  tab.value = '*'
}
const vFocus = { mounted: (el: HTMLElement) => el.focus() }
</script>

<template>
  <div v-if="game.aao.length || chosen.length" class="aao">
    <div v-if="tabs.length > 1 && game.aao.length" class="groups" role="group" aria-label="Gruppen der AAO-Vorlagen">
      <button v-for="t in tabs" :key="t.key" type="button" :aria-pressed="current === t.key" @click="tab = t.key">{{ t.label }}</button>
    </div>
    <div class="presets" role="group" aria-label="AAO-Vorlagen">
      <button
        v-for="{ preset, state } in shown" :key="preset.id" type="button" class="btn btn-small preset" :class="{ short: state?.missing }" :disabled="disabled"
        :style="{ background: preset.color, color: textOn(preset.color) }" :title="describe(preset, state)" @click="emit('choose', preset)"
      >
        <kbd v-if="preset.hotkey">{{ preset.hotkey }}</kbd> {{ preset.name }}
        <span v-if="preset.direct" class="mark" title="Alarmiert sofort">!</span>
        <small v-if="state?.missing">{{ state.missing }} {{ state.missing === 1 ? 'fehlt' : 'fehlen' }}</small>
        <small v-else-if="state?.last !== undefined">{{ formatDuration(state.last) }}</small>
      </button>
      <form v-if="naming" class="naming" @submit.prevent="save">
        <input v-model="name" v-focus class="input" maxlength="30" placeholder="Name der Vorlage" aria-label="Name der Vorlage" @keydown.esc.stop.prevent="naming = false" />
        <button class="btn btn-small btn-primary" :disabled="busy || !name.trim()">Speichern</button>
        <button type="button" class="btn btn-small" aria-label="Abbrechen" @click="naming = false"><UiIcon name="close" :size="11" /></button>
      </form>
      <button v-else-if="chosen.length && !game.simple" type="button" class="btn btn-small" :disabled="disabled || game.aao.length >= 50" title="Die ausgewählten Fahrzeuge als AAO-Vorlage speichern" @click="naming = true">Auswahl als Vorlage</button>
    </div>
  </div>
</template>

<style scoped>
.aao { display: grid; gap: 6px; margin-bottom: 8px; }
.groups { display: flex; gap: 14px; overflow-x: auto; border-bottom: 1px solid var(--line); }
.groups button { flex: none; padding: 4px 0; background: none; border: 0; border-bottom: 2px solid transparent; color: var(--text-muted); }
.groups button[aria-pressed='true'] { border-color: var(--brand-red); color: #fff; font-weight: 600; }
.presets { display: flex; flex-wrap: wrap; gap: 4px; }
.preset:hover:not(:disabled) { filter: brightness(1.15); }
.short { opacity: 0.65; }
kbd { font: inherit; opacity: 0.8; }
small { margin-left: 4px; font-variant-numeric: tabular-nums; opacity: 0.85; }
.mark { font-weight: 700; }
.naming { display: flex; gap: 4px; }
.naming .input { width: 170px; min-height: 0; padding: 2px 8px; }
</style>
