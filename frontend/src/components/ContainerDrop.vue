<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { storedContainers } from '@/lib/equipment'
import type { EquipmentType, Vehicle } from '@/lib/types'

/** Abrollbehälter eines Fahrzeugs an der Einsatzstelle absetzen, auf Wunsch holt es gleich den nächsten. */
const props = defineProps<{ vehicle: Vehicle; container: EquipmentType }>()
const game = useGame()
const open = ref(false)
const busy = ref(false)
const next = ref<number | ''>('')

const stored = computed(() => {
  const building = game.buildings.get(props.vehicle.buildingId)
  const carrier = game.vehicleType.get(props.vehicle.typeId)
  return building && carrier ? storedContainers(building, carrier, game.equipmentType) : []
})
async function drop() {
  busy.value = true
  await game.attempt(async () => {
    await api.dropContainer(props.vehicle.id, next.value || undefined)
    game.toast(next.value ? `${props.container.shortName} steht. ${props.vehicle.callsign} holt den nächsten.` : `${props.container.shortName} steht. ${props.vehicle.callsign} ist frei.`, 'success')
  })
  busy.value = false
  open.value = false
}
</script>

<template>
  <button v-if="!open" class="btn btn-small" :title="`${container.name} hier stehen lassen`" @click="open = true">{{ container.shortName }} absetzen</button>
  <form v-else class="drop" @submit.prevent="drop">
    <label>Danach
      <select v-model="next" class="input">
        <option value="">heimfahren, das Fahrzeug ist frei</option>
        <option v-for="{ item, type } in stored" :key="item.id" :value="item.id">{{ type.shortName }} holen und zurückkommen</option>
      </select>
    </label>
    <button class="btn btn-small btn-primary" :disabled="busy">Absetzen</button>
    <button type="button" class="btn btn-small btn-quiet" @click="open = false">Abbrechen</button>
  </form>
</template>

<style scoped>
.drop { display: flex; flex-wrap: wrap; align-items: end; justify-content: end; gap: 6px; }
label { display: grid; gap: 2px; font-size: 13px; }
.input { max-width: 260px; }
</style>
