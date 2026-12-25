<script setup lang="ts">
import { ref, watch } from 'vue'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { Named } from '../types'

/** Zielgruppe: alle, ein Verbund oder die Spieler von einem Rang bis zu einem anderen. Das Recht für die Verbundsverwaltung ist nicht nötig. */
export interface Audience {
  kind: 'ALL' | 'ALLIANCE' | 'LEVEL' | 'PLAYERS'
  allianceId?: number
  rankFrom?: number
  rankTo?: number
  names: string
}

defineProps<{ players?: boolean }>()
const model = defineModel<Audience>({ required: true })
const admin = useAdmin()
const search = ref('')
/** Ohne Untergrenze gälte die Auswahl leicht aus Versehen für alle, deshalb steht immer ein Rang da. */
watch(() => model.value.kind, (kind) => {
  if (kind === 'LEVEL') model.value.rankFrom ??= admin.ranks[0]?.id
}, { immediate: true })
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
      <option value="LEVEL">Nach Rang</option>
      <option value="ALLIANCE">Ein Verbund</option>
      <option v-if="players" value="PLAYERS">Einzelne Spieler</option>
    </select>
  </label>
  <template v-if="model.kind === 'LEVEL'">
    <label class="field">Von Rang
      <select v-model="model.rankFrom" class="input" required>
        <option v-for="r in admin.ranks" :key="r.id" :value="r.id">{{ r.icon }} {{ r.name }}</option>
      </select>
    </label>
    <label class="field">Bis Rang
      <select v-model="model.rankTo" class="input">
        <option :value="undefined">Bis zum höchsten</option>
        <option v-for="r in admin.ranks" :key="r.id" :value="r.id">{{ r.icon }} {{ r.name }}</option>
      </select>
    </label>
  </template>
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
