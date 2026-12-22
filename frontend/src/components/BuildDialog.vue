<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { BuildingType } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const props = defineProps<{ type: BuildingType; position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const name = ref(`${props.type.name} ${game.buildings.size + 1}`)
const busy = ref(false)

async function build() {
  busy.value = true
  const building = await game.attempt(() =>
    api.build(props.type.key, name.value, props.position.lat, props.position.lon),
  )
  busy.value = false
  if (building) {
    game.placing = null
    game.focusOn(building.lat, building.lon, 13)
    game.dialog = { kind: 'building', id: building.id }
    emit('close')
  }
}
</script>

<template>
  <BaseDialog :title="`${type.name} bauen`" @close="emit('close')">
    <form id="build" class="form" @submit.prevent="build">
      <label>Name der Wache <input v-model="name" class="input" maxlength="60" required /></label>
      <p>
        Kosten: <strong>{{ formatNumber(type.cost) }} Credits</strong>, {{ type.baseSlots }} Stellplätze.
        Dein Guthaben: {{ formatNumber(game.me?.credits ?? 0) }} Credits.
      </p>
    </form>
    <template #footer>
      <button class="btn btn-primary" form="build" :disabled="busy || (game.me?.credits ?? 0) < type.cost">
        Für {{ formatNumber(type.cost) }} Credits bauen
      </button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 16px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; }
</style>
