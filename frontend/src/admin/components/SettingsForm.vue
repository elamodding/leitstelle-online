<script setup lang="ts">
import { computed, ref } from 'vue'
import { useAdmin } from '../store'
import type { Setting, SettingValues } from '../types'
import { useUnsaved } from '../unsaved'

/** Formular für Spieleinstellungen, nach Gruppen. Gespeichert werden nur geänderte Werte. */
const props = defineProps<{ settings: Setting[]; save: (values: SettingValues) => Promise<Setting[]> }>()
const emit = defineEmits<{ saved: [settings: Setting[]] }>()
const admin = useAdmin()
const draft = ref<SettingValues>({})
const busy = ref(false)

const groups = computed(() => {
  const result = new Map<string, Setting[]>()
  for (const setting of props.settings) result.set(setting.group, [...(result.get(setting.group) ?? []), setting])
  return [...result]
})
const valueOf = (setting: Setting) => draft.value[setting.key] ?? setting.value
/** Faktoren erscheinen als Prozentwert. */
const scale = (setting: Setting) => (setting.kind === 'FACTOR' ? 100 : 1)
const shown = (setting: Setting) => Math.round(Number(valueOf(setting)) * scale(setting) * 1000) / 1000
const changed = computed(() => Object.keys(draft.value).length > 0)
useUnsaved(() => changed.value)

function change(setting: Setting, value: number | boolean) {
  if (typeof value === 'number' && Number.isNaN(value)) return
  const stored = typeof value === 'number' ? Math.round((value / scale(setting)) * 1e6) / 1e6 : value
  const next = { ...draft.value, [setting.key]: stored }
  if (stored === setting.value) delete next[setting.key]
  draft.value = next
}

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
    <div class="boxes">
      <fieldset v-for="[group, items] in groups" :key="group" class="box">
        <legend>{{ group }}</legend>
        <template v-for="item in items" :key="item.key">
          <label v-if="item.kind === 'BOOLEAN'" class="check">
            <input type="checkbox" :checked="valueOf(item) === true" @change="change(item, ($event.target as HTMLInputElement).checked)" /> {{ item.label }}
          </label>
          <label v-else-if="item.kind === 'CHOICE'" class="field">{{ item.label }}
            <select class="input" :value="valueOf(item)" @change="change(item, Number(($event.target as HTMLSelectElement).value))"><option v-for="(text, i) in item.options" :key="i" :value="i">{{ text }}</option></select>
          </label>
          <label v-else class="field">{{ item.label }}{{ item.kind === 'FACTOR' ? ' in %' : '' }}
            <input
              class="input" type="number" required :step="item.kind === 'INTEGER' ? 1 : 'any'" :min="item.min * scale(item)" :max="item.max * scale(item)"
              :value="shown(item)" @change="change(item, ($event.target as HTMLInputElement).valueAsNumber)"
            />
          </label>
        </template>
      </fieldset>
    </div>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !changed">Speichern</button>
      <button type="button" class="btn" :disabled="!changed" @click="draft = {}">Verwerfen</button>
    </div>
  </form>
</template>

<style scoped>
.settings { display: grid; gap: 12px; }
fieldset { margin: 0; }
legend { padding: 0 4px; font-weight: 600; }
</style>
