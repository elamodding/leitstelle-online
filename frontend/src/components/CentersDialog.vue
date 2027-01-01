<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { centerOf, centersOf, handledToday, inTraining, onCourse, onShift, quotaOf, standInOf } from '@/lib/dispatchers'
import type { Building, ControlMode } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import DispatcherSection from './DispatcherSection.vue'

/** Alle eigenen Leitstellen auf einen Blick, mit der Lage auf ihren Wachen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const chosen = ref<number>()
const centers = computed(() => centersOf(game.buildings.values(), game.me!.id))
const current = computed(() => centers.value.find((c) => c.id === chosen.value))
const MODES: Record<ControlMode, string> = { AWAY: 'arbeitet, wenn du weg bist', ANSWER: 'beantwortet immer Sprechwünsche', ALWAYS: 'hilft immer mit' }

/** Wachen und Fahrzeuge je Leitstelle, einmal für alle gezählt. */
const lage = computed(() => {
  const result = new Map(centers.value.map((c) => [c.id, { stations: 0, covered: 0, covering: 0, ready: 0, out: 0, off: 0 }]))
  const inCharge = new Map<number, number>()
  for (const b of game.buildings.values()) {
    if (b.userId !== game.me!.id || !(b.slots > 0)) continue
    const center = centerOf(b, centers.value)
    if (!center) continue
    inCharge.set(b.id, center.id)
    result.get(center.id)!.stations++
    const standIn = standInOf(b, centers.value, game.now)
    if (standIn) {
      result.get(center.id)!.covered++
      result.get(standIn.id)!.covering++
    }
  }
  for (const v of game.vehicles.values()) {
    const counts = result.get(inCharge.get(v.buildingId) ?? 0)
    if (!counts) continue
    if (v.missionId || [3, 4, 7, 8].includes(v.status)) counts.out++
    else if (!v.offDuty && (v.status === 1 || v.status === 2)) counts.ready++
    else counts.off++
  }
  return result
})
function staff(c: Building) {
  const people = c.control!.dispatchers
  const working = people.filter((d) => !inTraining(d, game.now) && !onCourse(d, game.now))
  return {
    total: people.length,
    desks: game.limits.dispatchers + c.control!.gear.desks,
    duty: working.filter((d) => onShift(d, game.now)).length,
    done: people.reduce((s, d) => s + handledToday(d, game.now), 0),
    quota: working.reduce((s, d) => s + quotaOf(d, c.control!, game.limits), 0),
  }
}
</script>

<template>
  <BaseDialog :title="current?.name ?? 'Leitstellen'" wide @close="emit('close')">
    <template v-if="current">
      <nav class="back"><button class="btn btn-small" @click="chosen = undefined">Alle Leitstellen</button>
        <button class="btn btn-small" @click="game.dialog = { kind: 'building', id: current.id, tab: 'expansion' }">Ausbauen</button></nav>
      <DispatcherSection :key="current.id" :building="current" />
    </template>
    <div v-else class="body">
      <p class="muted">{{ centers.length ? 'Klicke eine Leitstelle an, um Leute, Regeln und Wachen zu ändern.' : 'Du hast noch keine fertige Leitstelle.' }}</p>
      <ul>
        <li v-for="c in centers" :key="c.id">
          <button type="button" @click="chosen = c.id">
            <span class="who"><strong>{{ c.name }}</strong><small>{{ c.control!.kind }}, {{ MODES[c.control!.rules.mode] }}</small></span>
            <span class="number"><b>{{ staff(c).duty }}</b><small>im Dienst, {{ staff(c).total }} von {{ staff(c).desks }} Plätzen besetzt</small></span>
            <span class="number"><b>{{ staff(c).done }}<i>/{{ staff(c).quota }}</i></b><small>Einsätze heute</small></span>
            <span class="number"><b>{{ lage.get(c.id)!.stations }}</b><small>{{ lage.get(c.id)!.stations === 1 ? 'Wache' : 'Wachen' }}<template v-if="lage.get(c.id)!.covered">, noch vertreten</template><template v-if="lage.get(c.id)!.covering">, vertritt {{ lage.get(c.id)!.covering }} weitere</template></small></span>
            <span class="number vehicles"><b>{{ lage.get(c.id)!.ready }}</b><small>Fahrzeuge frei, {{ lage.get(c.id)!.out }} unterwegs, {{ lage.get(c.id)!.off }} nicht einsatzbereit</small></span>
          </button>
        </li>
      </ul>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 12px; padding: 14px 16px 18px; }
.back { display: flex; gap: 8px; padding: 12px 16px 0; }
p { margin: 0; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li button { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 18px; width: 100%; padding: 12px 14px; border: 0; border-radius: var(--radius); background: var(--surface-3); color: inherit; text-align: left; cursor: pointer; }
li button:hover { background: var(--hover); }
.who { flex: 1 1 200px; min-width: 0; overflow-wrap: anywhere; }
small { display: block; color: var(--text-muted); font-size: 12px; }
.number { flex: 0 1 130px; }
.vehicles { flex-basis: 170px; }
.number b { color: #fff; font-size: 18px; }
i { color: var(--text-muted); font-size: 14px; font-style: normal; }
</style>
