<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { KIND_NAMES, LOAD_KINDS, loadChoices, swapLoad, type LoadChoice } from '@/lib/equipment'
import { refittedType } from '@/lib/refit'
import type { Vehicle } from '@/lib/types'

/** Abrollbehälter, Anhänger und Rollcontainer direkt beim Alarmieren wechseln. Geht nur, solange das Fahrzeug auf der Wache steht. */
const props = defineProps<{ vehicle: Vehicle; /** Ausrüstungstypen, die der Einsatz braucht. */ needed?: ReadonlySet<number>; /** Fahrzeuge derselben Wache. */ stationed: Vehicle[] }>()
const game = useGame()
const busy = ref(false)
const root = ref<HTMLElement>()

const carrier = computed(() => refittedType(game.vehicleType.get(props.vehicle.typeId), props.vehicle))
const choices = computed(() => {
  const building = game.buildings.get(props.vehicle.buildingId)
  return building?.equipment.length && carrier.value ? loadChoices(props.vehicle, carrier.value, building, props.stationed, game.equipmentType) : undefined
})
const current = (kind: LoadChoice['type']['kind']) => choices.value?.loaded.filter((c) => c.type.kind === kind) ?? []
const wanted = (c: LoadChoice) => !!props.needed?.has(c.type.id)
/** Was der Einsatz braucht, steht oben. */
const ordered = (list: LoadChoice[]) => [...list].sort((a, b) => Number(wanted(b)) - Number(wanted(a)) || a.type.shortName.localeCompare(b.type.shortName, 'de'))
/** Anhänger und Abrollbehälter samt dem, was gerade verladen ist, Rollcontainer nur, was noch dazukann. */
const lists = computed(() => Object.fromEntries(LOAD_KINDS.map((kind) => [kind, ordered([...(kind === 'MODULE' ? [] : current(kind)), ...(choices.value?.options[kind] ?? [])])])) as Record<LoadChoice['type']['kind'], LoadChoice[]>)
const label = (c: LoadChoice) => `${c.type.shortName}${wanted(c) ? ' (wird gebraucht)' : ''}${c.from ? `, von ${c.from.callsign}` : ''}`
const single = computed(() => (['CONTAINER', 'TRAILER'] as const).filter((kind) => lists.value[kind].length))

async function send(next: LoadChoice[]) {
  if (busy.value) return false
  busy.value = true
  const frame = root.value?.closest('dialog')?.querySelector<HTMLElement>('[tabindex="-1"]')
  const result = await game.attempt(() => api.arrangeEquipment(props.vehicle.id, next.map((c) => c.item.id)))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
  // Das gesperrte Feld hat den Fokus verloren. Zurück ans Fenster, damit Enter gleich alarmiert.
  await nextTick()
  if (document.activeElement === document.body) frame?.focus()
  return !!result
}
/** Ein Klick daneben soll das Fahrzeug nicht auswählen. Nur das Auswahlfeld braucht seine eigene Wirkung. */
function keep(event: Event) {
  event.stopPropagation()
  if (!(event.target as HTMLElement).closest('select')) event.preventDefault()
}
const pick = (kind: LoadChoice['type']['kind'], event: Event) => lists.value[kind].find((c) => c.item.id === Number((event.target as HTMLSelectElement).value))

async function swap(kind: 'TRAILER' | 'CONTAINER', event: Event) {
  const select = event.target as HTMLSelectElement
  if (carrier.value) {
    const before = choices.value?.loaded ?? []
    const next = swapLoad(before, kind, pick(kind, event), carrier.value)
    const modules = (list: LoadChoice[]) => list.filter((c) => c.type.kind === 'MODULE').length
    const left = modules(before) - modules(next)
    if ((await send(next)) && left > 0) game.toast(`${left === 1 ? 'Ein Rollcontainer bleibt' : `${left} Rollcontainer bleiben`} auf der Wache, dafür ist jetzt kein Platz mehr.`)
  }
  // Ging es nicht, zeigt das Feld wieder, was wirklich verladen ist.
  select.value = String(current(kind)[0]?.item.id ?? '')
}
async function add(event: Event) {
  const next = pick('MODULE', event)
  if (next) await send([...(choices.value?.loaded ?? []), next])
  ;(event.target as HTMLSelectElement).value = ''
}
const drop = (c: LoadChoice) => send((choices.value?.loaded ?? []).filter((l) => l.item.id !== c.item.id))
</script>

<template>
  <span v-if="single.length || current('MODULE').length || lists.MODULE.length" ref="root" class="loads" @click="keep">
    <span v-for="kind in single" :key="kind" class="field">
      <span class="kind">{{ KIND_NAMES[kind] }}</span>
      <select class="input" :value="current(kind)[0]?.item.id ?? ''" :disabled="busy" :aria-label="`${vehicle.callsign}: ${KIND_NAMES[kind]}`" @change="swap(kind, $event)">
        <option value="">ohne</option>
        <option v-for="c in lists[kind]" :key="c.item.id" :value="c.item.id">{{ label(c) }}</option>
      </select>
    </span>
    <span v-if="current('MODULE').length || lists.MODULE.length" class="field">
      <span class="kind">{{ KIND_NAMES.MODULE }}</span>
      <button v-for="c in current('MODULE')" :key="c.item.id" type="button" class="chip" :disabled="busy" :aria-label="`${c.type.shortName} abladen`" title="Abladen" @click.prevent="drop(c)">{{ c.type.shortName }} ×</button>
      <select v-if="lists.MODULE.length" class="input" value="" :disabled="busy" :aria-label="`${vehicle.callsign}: Rollcontainer dazuladen`" @change="add">
        <option value="">dazuladen …</option>
        <option v-for="c in lists.MODULE" :key="c.item.id" :value="c.item.id">{{ label(c) }}</option>
      </select>
    </span>
  </span>
</template>

<style scoped>
.loads { display: flex; flex-wrap: wrap; gap: 4px 12px; margin-top: 4px; cursor: default; }
.field { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 6px; min-width: 0; }
.kind { color: var(--text-muted); font-size: 13px; }
.input { width: auto; max-width: 240px; min-height: 30px; padding: 2px 6px; font-size: 13px; }
.chip { min-height: 30px; padding: 2px 8px; background: #f1efea; border: 0; border-radius: var(--radius); color: #131313; font-size: 13px; }
@media (pointer: coarse) { .input, .chip { min-height: 40px; } }
@media (max-width: 600px) { .input { max-width: 100%; } }
</style>
