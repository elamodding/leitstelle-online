<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isHome as home } from '@/lib/courses'
import { KIND_NAMES, loadProblem, rolesFrom, storageOf, usable } from '@/lib/equipment'
import { refittedType } from '@/lib/refit'
import { formatNumber } from '@/lib/format'
import { requiredText } from '@/lib/staff'
import { pictureOf } from '@/lib/graphics'
import type { Building, BuildingType, Equipment, EquipmentType, Vehicle } from '@/lib/types'
import PackPicture from './PackPicture.vue'

/** Anhänger, Abrollbehälter und Rollcontainer einer Wache, auf Wunsch nur die für ein Fahrzeug. */
const props = defineProps<{ building: Building; type?: BuildingType; vehicle?: Vehicle }>()
const game = useGame()
const busy = ref(false)
const selling = ref<{ id: number; price: number }>()

const typeOf = (item: Equipment) => game.equipmentType.get(item.typeId)
const picture = (item: Equipment) => pictureOf(game.looks.equipment(props.building.userId, props.building.id, typeOf(item)?.key))
const loadedOn = (vehicle: Vehicle, except?: Equipment) => props.building.equipment
  .filter((e) => e.vehicleId === vehicle.id && e.id !== except?.id).map(typeOf).filter((t): t is EquipmentType => !!t)
const problem = (item: Equipment, vehicle: Vehicle) => {
  const type = typeOf(item)
  const carrier = refittedType(game.vehicleType.get(vehicle.typeId), vehicle, game.limits)
  return type && carrier ? loadProblem(type, carrier, loadedOn(vehicle, item)) : 'passt nicht'
}
const stationed = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.building.id))
const carrierOf = (item: Equipment) => stationed.value.find((v) => v.id === item.vehicleId)
const idle = (item: Equipment) => !!carrierOf(item) && !usable(typeOf(item)!, carrierOf(item)!)
/** Ein Fahrzeug unterwegs behält seine Ausrüstung. */
const away = (item: Equipment) => !!carrierOf(item) && !home(carrierOf(item)!)
/** Was dem Anhänger fehlt und wo es das gibt, damit niemand rätseln muss. */
function idleText(item: Equipment) {
  const type = typeOf(item)!
  const still = rolesFrom(type, carrierOf(item)!).map((key) => game.vehicleRoles.find((r) => r.key === key)?.label ?? key)
  return `${still.length ? `Zählt gerade nur als ${still.join(', ')}` : 'Wirkt gerade nicht'}. Der Besatzung fehlen Kräfte oder Ausbildungen.`
}
const choices = (item: Equipment) => stationed.value.filter((v) => v.id === item.vehicleId || (home(v) && problem(item, v) !== 'passt nicht'))
const items = computed(() => props.building.equipment.filter((item) => typeOf(item)
  && (!props.vehicle || !item.dropped && ( item.vehicleId === props.vehicle.id || (!item.vehicleId && !problem(item, props.vehicle)))))
  .sort((a, b) => (typeOf(a)?.capabilities.order ?? 0) - (typeOf(b)?.capabilities.order ?? 0) || a.id - b.id))
const stored = computed(() => props.building.equipment.reduce((sum, e) => sum + (typeOf(e)?.size ?? 0), 0))
const storage = computed(() => storageOf(props.building, props.type))
const hint = (type: EquipmentType) => [
  type.minCrew ? `ab ${type.minCrew} Kräften im Fahrzeug` : '', type.requiredTrainings.length ? `mit ${requiredText(type, game.trainings)}` : '',
].filter(Boolean).join(', ')

async function run(action: () => Promise<Building>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
const load = (item: Equipment, vehicle?: number) => run(() => api.loadEquipment(item.id, vehicle))
/** Erst nachsehen, was es dafür gibt, dann verkaufen. */
async function sell(item: Equipment) {
  if (selling.value?.id !== item.id) {
    const offer = await game.attempt(() => api.equipmentResale(item.id))
    selling.value = offer ? { id: item.id, price: offer.price } : undefined
    return
  }
  const { price } = selling.value
  selling.value = undefined
  await run(() => api.sellEquipment(item.id, price))
}
const select = (item: Equipment, event: Event) => load(item, Number((event.target as HTMLSelectElement).value) || undefined)
</script>

<template>
  <section class="equipment">
    <p v-if="!vehicle && (storage || stored)" class="muted">Lager: {{ stored }} von {{ storage }} Plätzen belegt</p>
    <ul v-if="items.length">
      <li v-for="item in items" :key="item.id">
        <PackPicture v-if="picture(item)" class="thumb" :picture="picture(item)!" :height="40" />
        <span class="name"><strong>{{ typeOf(item)!.shortName }}</strong>
          <small class="muted">{{ KIND_NAMES[typeOf(item)!.kind] }}<template v-if="hint(typeOf(item)!)">, wirkt {{ hint(typeOf(item)!) }}</template></small>
          <small v-if="idle(item)" class="warn">{{ idleText(item) }}</small></span>
        <button v-if="vehicle" class="btn btn-small" :disabled="busy || !home(vehicle)" @click="load(item, item.vehicleId ? undefined : vehicle.id)">
          {{ item.vehicleId ? 'Abladen' : 'Verladen' }}
        </button>
        <template v-else>
          <template v-if="item.dropped">
            <span class="muted">{{ game.containers.has(item.id) ? `steht in ${game.containers.get(item.id)?.address}` : 'steht auf einem abgesetzten Abrollbehälter' }}</span>
            <button v-if="game.containers.has(item.id)" class="btn btn-small" @click="game.dialog = { kind: 'container', id: item.id }">{{ game.containers.get(item.id)?.fetchedBy ? 'Wird abgeholt' : 'Abholen' }}</button>
          </template>
          <span v-else-if="away(item)" class="muted">unterwegs mit {{ carrierOf(item)?.callsign }}</span>
          <select v-else class="input" :value="item.vehicleId ?? ''" :disabled="busy" :aria-label="`${typeOf(item)!.shortName} verladen auf`" @change="select(item, $event)">
            <option value="">steht auf der Wache</option>
            <option v-for="v in choices(item)" :key="v.id" :value="v.id" :disabled="!!problem(item, v)">{{ v.callsign }} · {{ game.vehicleType.get(v.typeId)?.shortName }}{{ problem(item, v) ? ` (${problem(item, v)})` : '' }}</option>
          </select>
          <button v-if="!item.dropped" class="btn btn-small" :disabled="busy || away(item)" :aria-label="`${typeOf(item)!.shortName} verkaufen`" @click="sell(item)" @blur="selling = undefined">
            {{ selling?.id === item.id ? `Für ${formatNumber(selling.price)} Credits verkaufen?` : 'Verkaufen' }}
          </button>
        </template>
      </li>
    </ul>
    <p v-else class="empty">{{ vehicle ? 'Auf der Wache steht nichts, was dieses Fahrzeug mitnehmen kann.' : 'Noch keine Anhänger, Abrollbehälter oder Rollcontainer.' }}</p>
  </section>
</template>

<style scoped>
.equipment { display: grid; gap: 8px; padding: 0 10px 10px; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; padding: 8px 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.name { flex: 1 1 200px; }
.name small { display: block; }
.thumb { flex: none; width: 72px; }
.warn { color: var(--fms-3); }
.input { width: auto; min-width: 220px; max-width: 100%; }
</style>
