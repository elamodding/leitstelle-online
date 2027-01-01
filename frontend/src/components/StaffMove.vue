<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isHome } from '@/lib/courses'
import { fittedType } from '@/lib/drone'
import { formatNumber } from '@/lib/format'
import { moveProblem, moveTargets, passengerSeats } from '@/lib/staffMove'
import type { Building, Member, Vehicle } from '@/lib/types'

/** Bringt ausgewähltes Personal mit einem Fahrzeug auf eine andere eigene Wache. */
const props = defineProps<{ building: Building; members: Member[]; chosen: Member[] }>()
const emit = defineEmits<{ moved: []; close: [] }>()
const game = useGame()
const busy = ref(false)
const target = ref(0)
const vehicle = ref(0)

const seats = (v: Vehicle) => passengerSeats(fittedType(game.vehicleType.get(v.typeId), v))
const byName = (a: string, b: string) => a.localeCompare(b, 'de', { numeric: true })
const targets = computed(() => moveTargets(props.building, [...game.buildings.values()], game.buildingType, game.me?.id).sort((a, b) => byName(a.name, b.name)))
const vehicles = computed(() => [...game.vehicles.values()]
  .filter((v) => v.buildingId === props.building.id && isHome(v) && !v.outOfService && !v.refitUntil && !v.restock?.until && seats(v) > 0)
  .sort((a, b) => byName(a.callsign, b.callsign)))
const picked = computed(() => vehicles.value.find((v) => v.id === vehicle.value))
const goal = computed(() => targets.value.find((b) => b.id === target.value))
const fee = computed(() => props.chosen.length * game.limits.staffMoveFee)
const problem = computed(() => moveProblem(props.chosen, props.members, goal.value, picked.value, game.vehicleType))

async function start() {
  busy.value = true
  const done = await game.attempt(async () => {
    await api.moveStaff(props.building.id, { ids: props.chosen.map((m) => m.id), vehicleId: vehicle.value, targetId: target.value, fee: fee.value })
    return true
  })
  busy.value = false
  if (done) emit('moved')
}
</script>

<template>
  <section class="move" aria-label="Personal verlegen">
    <h4>Personal verlegen</h4>
    <p class="muted">Ein Fahrzeug dieser Wache bringt die Ausgewählten hin. Eine weitere Person fährt und kommt mit dem Fahrzeug zurück. So lange ist es nicht alarmierbar.</p>
    <p v-if="!targets.length" class="empty">Du hast keine andere fertige Wache dieser Organisation.</p>
    <template v-else>
      <div class="fields">
        <label class="field"><span>Neue Wache</span>
          <select v-model.number="target" class="input">
            <option :value="0" disabled>Bitte wählen</option>
            <option v-for="b in targets" :key="b.id" :value="b.id">{{ b.name }}{{ b.place ? `, ${b.place}` : '' }} ({{ b.personnel }} von {{ b.personnelCapacity }} Plätzen belegt)</option>
          </select></label>
        <label class="field"><span>Fahrzeug</span>
          <select v-model.number="vehicle" class="input">
            <option :value="0" disabled>Bitte wählen</option>
            <option v-for="v in vehicles" :key="v.id" :value="v.id">{{ v.callsign }} ({{ game.vehicleType.get(v.typeId)?.shortName }}, {{ seats(v) }} Mitfahrer)</option>
          </select></label>
      </div>
      <p v-if="!vehicles.length" class="empty">Auf dieser Wache steht gerade kein Fahrzeug mit Platz für Mitfahrer.</p>
      <p v-else-if="problem" class="muted" role="status">{{ problem }}</p>
    </template>
    <div class="actions">
      <span v-if="fee" class="fee">Bearbeitungsgebühr für den Papierkram: <strong>{{ formatNumber(fee) }} Credits</strong></span>
      <button type="button" class="btn" :disabled="busy" @click="emit('close')">Abbrechen</button>
      <button type="button" class="btn btn-primary" :disabled="busy || !!problem" @click="start">Losfahren</button>
    </div>
  </section>
</template>

<style scoped>
.move { margin: 0 10px 12px; padding: 12px; border: 1px solid var(--line); border-radius: 6px; }
h4 { margin: 0 0 6px; font-size: 14px; }
.fields { display: flex; flex-wrap: wrap; gap: 10px; margin: 10px 0; }
.field { flex: 1 1 220px; min-width: 0; }
.field .input { width: 100%; }
.actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; margin-top: 10px; }
.fee { margin-right: auto; }
</style>
