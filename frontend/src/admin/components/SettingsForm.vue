<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { useAdmin } from '../store'
import type { Setting, SettingValues } from '../types'
import { useUnsaved } from '../unsaved'

/**
 * Formular für Spieleinstellungen: links die Gruppen, rechts die gewählte. Suche und „nur geänderte“ gehen über alle Gruppen.
 * Gespeichert werden nur geänderte Werte. `focus` ist der Schlüssel einer Einstellung, zu der gesprungen wird.
 */
const props = defineProps<{ settings: Setting[]; save: (values: SettingValues) => Promise<Setting[]>; focus?: string }>()
const emit = defineEmits<{ saved: [settings: Setting[]] }>()
const admin = useAdmin()
const draft = ref<SettingValues>({})
const busy = ref(false)
const text = ref('')
const adjusted = ref(false)
const group = ref<string>()

const names = computed(() => [...new Set(props.settings.map((s) => s.group))])
const current = computed(() => (group.value && names.value.includes(group.value) ? group.value : names.value[0]))
const valueOf = (setting: Setting) => draft.value[setting.key] ?? setting.value
const isAdjusted = (setting: Setting) => valueOf(setting) !== setting.standard
const words = computed(() => text.value.trim().toLowerCase().split(/\s+/).filter(Boolean))
const everywhere = computed(() => words.value.length > 0 || adjusted.value)
const matches = (s: Setting) => (!adjusted.value || isAdjusted(s) || s.key in draft.value) && words.value.every((w) => `${s.group} ${s.label}`.toLowerCase().includes(w))
const shownGroups = computed(() => names.value
  .filter((name) => everywhere.value || name === current.value)
  .map((name) => ({ name, items: props.settings.filter((s) => s.group === name && matches(s)) }))
  .filter((g) => g.items.length))
const inGroup = (name: string) => props.settings.filter((s) => s.group === name)

/** Faktoren erscheinen als Prozentwert. */
const scale = (setting: Setting) => (setting.kind === 'FACTOR' ? 100 : 1)
const scaled = (setting: Setting, value: number | boolean) => Math.round(Number(value) * scale(setting) * 1000) / 1000
function standardText(setting: Setting): string {
  if (setting.kind === 'BOOLEAN') return setting.standard ? 'an' : 'aus'
  if (setting.kind === 'CHOICE') return setting.options[Number(setting.standard)] ?? String(setting.standard)
  return `${formatNumber(scaled(setting, setting.standard))}${setting.kind === 'FACTOR' ? ' %' : ''}`
}
const changed = computed(() => Object.keys(draft.value).length)
// Ein Sprung zu einer anderen Einstellung derselben Seite lässt das Formular stehen.
useUnsaved(() => changed.value > 0, 'einstellungen/')

function set(setting: Setting, stored: number | boolean) {
  const next = { ...draft.value, [setting.key]: stored }
  if (stored === setting.value) delete next[setting.key]
  draft.value = next
}
function change(setting: Setting, value: number | boolean) {
  if (typeof value === 'number' && Number.isNaN(value)) return
  set(setting, typeof value === 'number' ? Math.round((value / scale(setting)) * 1e6) / 1e6 : value)
}
function open(name: string) {
  text.value = ''
  adjusted.value = false
  group.value = name
}

watch([() => props.focus, () => props.settings.length], async ([key]) => {
  const setting = props.settings.find((s) => s.key === key)
  if (!setting) return
  open(setting.group)
  await nextTick()
  const row = document.getElementById(`setting-${setting.key}`)
  row?.scrollIntoView({ block: 'center' })
  row?.querySelector<HTMLElement>('input, select')?.focus({ preventScroll: true })
}, { immediate: true })

async function submit() {
  busy.value = true
  const result = await admin.attempt(() => props.save(draft.value))
  busy.value = false
  if (!result) return
  draft.value = {}
  admin.notify('Einstellungen gespeichert')
  emit('saved', result)
}
</script>

<template>
  <form class="settings" @submit.prevent="submit">
    <div class="actions">
      <input v-model="text" class="input search" type="search" placeholder="Einstellung suchen" aria-label="Einstellung suchen" @keydown.enter.prevent />
      <label class="check"><input v-model="adjusted" type="checkbox" /> Nur vom Standard abweichende</label>
    </div>
    <div class="layout">
      <nav aria-label="Gruppen">
        <button v-for="name in names" :key="name" type="button" :aria-current="!everywhere && name === current ? 'true' : undefined" @click="open(name)">
          {{ name }}<b v-if="inGroup(name).filter(isAdjusted).length" class="count soft" title="weichen vom Standard ab">{{ inGroup(name).filter(isAdjusted).length }}</b>
        </button>
      </nav>
      <label class="field pick">Gruppe
        <select class="input" :value="everywhere ? '' : current" @change="open(($event.target as HTMLSelectElement).value)">
          <option v-if="everywhere" value="" disabled>alle durchsucht</option><option v-for="name in names" :key="name">{{ name }}</option>
        </select>
      </label>
      <div class="groups">
        <fieldset v-for="g in shownGroups" :key="g.name" class="box">
          <legend>{{ g.name }}</legend>
          <div v-for="item in g.items" :id="`setting-${item.key}`" :key="item.key" class="row" :class="{ edited: item.key in draft, target: item.key === focus }">
            <label v-if="item.kind === 'BOOLEAN'" class="check">
              <input type="checkbox" :checked="valueOf(item) === true" @change="change(item, ($event.target as HTMLInputElement).checked)" /> {{ item.label }}
            </label>
            <template v-else>
              <label :for="`input-${item.key}`">{{ item.label }}{{ item.kind === 'FACTOR' ? ' in %' : '' }}</label>
              <select v-if="item.kind === 'CHOICE'" :id="`input-${item.key}`" class="input" :value="valueOf(item)" @change="change(item, Number(($event.target as HTMLSelectElement).value))"><option v-for="(option, i) in item.options" :key="i" :value="i">{{ option }}</option></select>
              <input
                v-else :id="`input-${item.key}`" class="input" type="number" required :step="item.kind === 'INTEGER' ? 1 : 'any'" :min="item.min * scale(item)" :max="item.max * scale(item)"
                :value="scaled(item, valueOf(item))" @change="change(item, ($event.target as HTMLInputElement).valueAsNumber)"
              />
            </template>
            <span class="standard muted">
              <template v-if="isAdjusted(item)">Standard: {{ standardText(item) }} <button type="button" class="link" @click="set(item, item.standard)">zurücksetzen</button></template>
              <template v-else-if="item.kind !== 'BOOLEAN' && item.kind !== 'CHOICE'">{{ formatNumber(item.min * scale(item)) }} bis {{ formatNumber(item.max * scale(item)) }}</template>
            </span>
          </div>
        </fieldset>
        <p v-if="!shownGroups.length" class="empty">{{ adjusted && !words.length ? 'Alles steht auf dem Standard.' : 'Keine passende Einstellung.' }}</p>
      </div>
    </div>
    <div class="actions save" :class="{ open: changed }">
      <button class="btn btn-primary" :disabled="busy || !changed">Speichern</button>
      <button type="button" class="btn" :disabled="!changed" @click="draft = {}">Verwerfen</button>
      <span class="muted" role="status">{{ changed ? `${changed} ${changed === 1 ? 'Änderung' : 'Änderungen'} noch nicht gespeichert` : '' }}</span>
    </div>
  </form>
</template>

<style scoped>
.settings { display: grid; gap: 12px; }
.search { width: min(320px, 100%); }
.layout { display: grid; grid-template-columns: 240px minmax(0, 1fr); gap: 14px; align-items: start; }
nav { position: sticky; top: 8px; display: grid; max-height: calc(100vh - 150px); overflow: auto; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
nav button { display: flex; align-items: center; justify-content: space-between; gap: 6px; padding: 7px 10px; background: none; border: 0; border-left: 3px solid transparent; color: var(--text); text-align: left; cursor: pointer; }
nav button:hover { background: var(--hover); }
nav [aria-current] { border-color: var(--accent); background: var(--surface-3); color: #fff; font-weight: 600; }
.pick { display: none; }
.groups { display: grid; gap: 14px; }
fieldset { gap: 0; margin: 0; }
legend { padding: 0 4px; color: #fff; font-weight: 600; }
.row { display: grid; grid-template-columns: minmax(0, 1fr) minmax(110px, 190px) minmax(120px, 210px); align-items: center; gap: 4px 14px; padding: 7px 8px; border-left: 3px solid transparent; }
.row + .row { border-top: 1px solid var(--line); }
.row .check { grid-column: span 2; }
.edited { border-left-color: #c98500; }
.target { background: var(--surface-3); }
.standard { font-size: 13px; }
.save { position: sticky; bottom: 0; padding: 10px 0; background: var(--surface-1); }
.save.open { border-top: 1px solid var(--line); }
@media (max-width: 1000px) {
  .layout { grid-template-columns: minmax(0, 1fr); }
  nav { display: none; }
  .pick { display: grid; }
}
@media (max-width: 640px) {
  .row { grid-template-columns: minmax(0, 1fr); }
  .row .check { grid-column: auto; }
}
</style>
