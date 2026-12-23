<script setup lang="ts">
import { ref, watch } from 'vue'
import { adminApi } from '../api'
import { LEVEL_LABEL } from '../labels'
import type { Named, PlayerLevel } from '../types'

/** Zielgruppe: alle, ein Verbund oder eine Spielerstufe. Das Recht für die Verbundsverwaltung ist nicht nötig. */
export interface Audience {
  kind: 'ALL' | 'ALLIANCE' | 'LEVEL' | 'PLAYERS'
  allianceId?: number
  level?: PlayerLevel
  names: string
}

defineProps<{ players?: boolean }>()
const model = defineModel<Audience>({ required: true })
const search = ref('')
const found = ref<(Named & { tag: string })[]>([])

watch([search, () => model.value.kind], async ([text, kind]) => {
  if (kind !== 'ALLIANCE') return
  const result = await adminApi.allianceNames(text).catch(() => [])
  if (text === search.value) found.value = result
})
</script>

<template>
  <label class="field">Empfänger
    <select v-model="model.kind" class="input">
      <option value="ALL">Alle Spieler</option>
      <option value="LEVEL">Eine Spielerstufe</option>
      <option value="ALLIANCE">Ein Verbund</option>
      <option v-if="players" value="PLAYERS">Einzelne Spieler</option>
    </select>
  </label>
  <label v-if="model.kind === 'LEVEL'" class="field">Spielerstufe
    <select v-model="model.level" class="input" required><option v-for="(label, key) in LEVEL_LABEL" :key="key" :value="key">{{ label }}</option></select>
  </label>
  <template v-if="model.kind === 'ALLIANCE'">
    <label class="field">Verbund suchen <input v-model="search" class="input" type="search" placeholder="Name oder Kürzel" @keydown.enter.prevent /></label>
    <label class="field">Verbund
      <select v-model="model.allianceId" class="input" required>
        <option v-if="model.allianceId && !found.some((a) => a.id === model.allianceId)" :value="model.allianceId">Nr. {{ model.allianceId }}</option>
        <option v-for="a in found" :key="a.id" :value="a.id">{{ a.name }} [{{ a.tag }}]</option>
      </select>
    </label>
  </template>
  <label v-if="model.kind === 'PLAYERS'" class="field full">Namen, einer je Zeile <textarea v-model="model.names" class="input" rows="3" required /></label>
</template>
