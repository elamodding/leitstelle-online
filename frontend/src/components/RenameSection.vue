<script setup lang="ts">
import { ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { Building } from '@/lib/types'

const props = defineProps<{ building: Building }>()
const game = useGame()
const name = ref(props.building.name)
const busy = ref(false)
watch(() => props.building.name, (n) => (name.value = n))

async function rename() {
  busy.value = true
  const renamed = await game.attempt(() => api.renameBuilding(props.building, name.value.trim()))
  busy.value = false
  if (renamed) game.buildings.set(renamed.id, renamed)
}
</script>

<template>
  <section>
    <h3>Gebäude umbenennen</h3>
    <form @submit.prevent="rename">
      <input v-model="name" class="input" maxlength="60" aria-label="Name des Gebäudes" />
      <button class="btn" :disabled="busy || !name.trim() || name.trim() === building.name">Umbenennen</button>
    </form>
  </section>
</template>

<style scoped>
section { display: grid; gap: 8px; }
h3 { font-size: 15px; }
form { display: flex; gap: 8px; }
input { flex: 1; min-width: 0; max-width: 360px; }
</style>
