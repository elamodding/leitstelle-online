<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { describePreset, textOn } from '@/lib/aao'
import { api } from '@/lib/api'
import type { AaoItem, AaoPreset } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import UiIcon from './UiIcon.vue'

/** Editor für die Alarm- und Ausrückeordnung. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const deleting = ref<number>()

interface Row {
  /** `role:LF` oder `type:lf-20` */
  choice: string
  count: number
}
interface Draft {
  id?: number
  name: string
  hotkey?: number
  color: string
  rows: Row[]
}
const draft = ref<Draft>()

const taken = computed(() => new Map(game.aao.filter((p) => p.hotkey && p.id !== draft.value?.id).map((p) => [p.hotkey, p.name])))
const describe = (items: AaoItem[]) => describePreset(items, game.vehicleRoles, game.vehicleTypes)
const complete = computed(() => {
  const rows = draft.value?.rows ?? []
  return !!draft.value?.name.trim() && rows.length > 0 && new Set(rows.map((r) => r.choice)).size === rows.length
    && rows.every((r) => r.choice && Number.isInteger(r.count) && r.count >= 1 && r.count <= 50)
})

function create() {
  const free = [1, 2, 3, 4, 5, 6, 7, 8, 9].find((key) => !game.aao.some((p) => p.hotkey === key))
  draft.value = { name: '', hotkey: free, color: '#c92a2a', rows: [{ choice: 'role:LF', count: 1 }] }
}
function edit(preset: AaoPreset) {
  draft.value = {
    id: preset.id,
    name: preset.name,
    hotkey: preset.hotkey,
    color: preset.color,
    rows: preset.items.map((i) => ({ choice: `${i.kind}:${i.key}`, count: i.count })),
  }
}

async function run(action: () => Promise<AaoPreset[]>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'aao.updated', at: '', data: result })
  busy.value = false
  return !!result
}

async function save() {
  if (!draft.value) return
  const { id, name, hotkey, color, rows } = draft.value
  const items = rows.map(({ choice, count }) => {
    const [kind, key] = choice.split(':') as [AaoItem['kind'], string]
    return { kind, key, count }
  })
  if (await run(() => api.saveAao(id, { name: name.trim(), hotkey, color, items }))) draft.value = undefined
}

async function remove(id: number) {
  if (deleting.value !== id) {
    deleting.value = id
    return
  }
  deleting.value = undefined
  if (await run(() => api.deleteAao(id)) && draft.value?.id === id) draft.value = undefined
}

function move(index: number, by: number) {
  const ids = game.aao.map((p) => p.id)
  const [id] = ids.splice(index, 1)
  if (id !== undefined) ids.splice(index + by, 0, id)
  void run(() => api.orderAao(ids))
}
</script>

<template>
  <BaseDialog title="Alarm- und Ausrückeordnung" @close="emit('close')">
    <p class="text muted">
      Eine Vorlage wählt im Einsatzfenster die nächsten freien Fahrzeuge nach Fahrzeit aus. Mit den Tasten 1 bis 9 geht das ohne Maus.
    </p>
    <table v-if="game.aao.length" class="table cards" data-guide="aao-list">
      <thead><tr><th>Taste</th><th>Vorlage</th><th>Fahrzeuge</th><th /></tr></thead>
      <tbody>
        <tr v-for="(preset, index) in game.aao" :key="preset.id">
          <td data-label="Taste">{{ preset.hotkey ?? '–' }}</td>
          <td><span class="chip" :style="{ background: preset.color, color: textOn(preset.color) }">{{ preset.name }}</span></td>
          <td class="main">{{ describe(preset.items) }}</td>
          <td class="num">
            <button class="btn btn-small" :disabled="busy || index === 0" :aria-label="`${preset.name} nach oben`" @click="move(index, -1)"><UiIcon name="up" /></button>
            <button class="btn btn-small" :disabled="busy || index === game.aao.length - 1" :aria-label="`${preset.name} nach unten`" @click="move(index, 1)"><UiIcon name="down" /></button>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${preset.name} bearbeiten`" @click="edit(preset)">Bearbeiten</button>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${preset.name} löschen`" @click="remove(preset.id)" @blur="deleting = undefined">
              {{ deleting === preset.id ? 'Wirklich löschen?' : 'Löschen' }}
            </button>
          </td>
        </tr>
      </tbody>
    </table>
    <p v-else class="empty" data-guide="aao-list">Du hast noch keine Vorlage.</p>

    <p v-if="!draft" class="text"><button class="btn btn-primary" data-guide="aao-new" @click="create">Neue Vorlage</button></p>
    <form v-else class="form" data-guide="aao-new" @submit.prevent="save">
      <h3>{{ draft.id ? 'Vorlage bearbeiten' : 'Neue Vorlage' }}</h3>
      <div class="line">
        <label class="grow">Name <input v-model="draft.name" class="input" maxlength="30" required placeholder="z. B. B2" /></label>
        <label>Taste
          <select v-model="draft.hotkey" class="input">
            <option :value="undefined">keine</option>
            <option v-for="key in 9" :key="key" :value="key" :disabled="taken.has(key)">{{ key }}{{ taken.has(key) ? ` (${taken.get(key)})` : '' }}</option>
          </select>
        </label>
        <label>Farbe <input v-model="draft.color" class="color" type="color" /></label>
      </div>
      <div v-for="(row, index) in draft.rows" :key="index" class="line">
        <input v-model.number="row.count" class="input count" type="number" min="1" max="50" required aria-label="Anzahl" />
        <select v-model="row.choice" class="input grow" aria-label="Fahrzeugart">
          <optgroup label="Funktion">
            <option v-for="role in game.vehicleRoles" :key="role.key" :value="`role:${role.key}`">{{ role.label }}</option>
          </optgroup>
          <optgroup label="Genauer Fahrzeugtyp">
            <option v-for="type in game.vehicleTypes" :key="type.key" :value="`type:${type.key}`">{{ type.shortName }}</option>
          </optgroup>
        </select>
        <button type="button" class="btn" :disabled="draft.rows.length === 1" aria-label="Zeile entfernen" @click="draft.rows.splice(index, 1)"><UiIcon name="close" /></button>
      </div>
      <p><button type="button" class="btn btn-small" :disabled="draft.rows.length >= 20" @click="draft.rows.push({ choice: '', count: 1 })">Fahrzeugart hinzufügen</button></p>
      <div class="line">
        <button class="btn btn-primary" :disabled="busy || !complete">Speichern</button>
        <button type="button" class="btn" @click="draft = undefined">Abbrechen</button>
      </div>
    </form>
  </BaseDialog>
</template>

<style scoped>
.text { padding: 10px; }
.chip { padding: 2px 8px; border-radius: var(--radius); font-weight: 600; }
.form { display: grid; gap: 10px; padding: 12px 10px; border-top: 1px solid var(--line); }
h3 { font-size: 15px; }
.line { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 8px; }
.line label { display: grid; gap: 4px; }
.grow { flex: 1 1 180px; }
.count { width: 72px; }
.color { width: 60px; height: 34px; padding: 2px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--brand-black); }
</style>
