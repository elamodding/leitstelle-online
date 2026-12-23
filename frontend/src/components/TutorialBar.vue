<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isUnfinished, remaining } from '@/lib/construction'
import { formatDuration, formatNumber } from '@/lib/format'
import { tutorialStep } from '@/lib/tutorial'

const game = useGame()
const own = computed(() => [...game.buildings.values()].filter((b) => !b.allianceId))
const station = computed(() => own.value.find((b) => b.slots > 0))
const missions = computed(() => [...game.missions.values()].filter((m) => game.isMine({ userId: m.ownerId }) && !m.major))
const step = computed(() => tutorialStep(own.value, [...game.vehicles.values()], missions.value))
const number = computed(() => ({ station: 1, build: 2, vehicle: 3, wait: 4, alarm: 4, work: 4 })[step.value])
const fireStation = computed(() => game.buildingTypes.find((t) => t.key === 'feuerwache' && t.active))
/** Das Fahrzeug, mit dem die Organisation der ersten Wache anfängt. */
const firstVehicle = computed(() => {
  const org = station.value && game.buildingType.get(station.value.typeId)?.org
  return org === 'ems' ? 'einen Rettungswagen (RTW)' : org === 'police' ? 'einen Funkstreifenwagen (FuStW)' : 'ein Löschfahrzeug, zum Beispiel ein LF 20'
})
const paused = computed(() => step.value === 'wait' && game.me?.gameSpeed === 0)

function place() {
  if (fireStation.value) game.placing = { kind: 'building', name: fireStation.value.name, type: fireStation.value, alliance: false }
}
const site = computed(() => own.value.find(isUnfinished))
const busy = ref(false)
async function finish() {
  const building = site.value
  const work = building?.constructions[0]
  if (!building || !work) return
  busy.value = true
  const result = await game.attempt(() => api.skipConstruction(building, work.id))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
function openMission() {
  const mission = missions.value.find((m) => step.value === 'alarm' || m.vehicleIds.length) ?? missions.value[0]
  if (mission) game.dialog = { kind: 'mission', id: mission.id }
}
</script>

<template>
  <section class="tutorial" aria-label="Einführung">
    <span class="count">Schritt {{ number }} von 4</span>
    <p role="status">
      <template v-if="step === 'station' && game.placing">Suche oben deinen Ort oder zoome in die Karte und tippe dann auf die Stelle, an der die Wache stehen soll.</template>
      <template v-else-if="step === 'station'">Willkommen in deiner Leitstelle! Baue zuerst eine Feuerwache und wähle gleich ihr erstes Fahrzeug. Du hast {{ formatNumber(game.me?.credits ?? 0) }} Credits.</template>
      <template v-else-if="step === 'build' && site">Deine Wache wird gebaut und ist in {{ formatDuration(remaining(site.constructions[0]!, game.now)) }} fertig. Jeder Bau braucht Zeit, auch Ausbaustufen und Erweiterungen. Warten kannst du mit Credits abkürzen. Dein erstes Gebäude darfst du kostenlos sofort fertigstellen.</template>
      <template v-else-if="step === 'vehicle'">Deine Wache braucht ein Fahrzeug. Öffne sie und kaufe {{ firstVehicle }}.</template>
      <template v-else-if="paused">Das Spiel ist pausiert. Schalte in der Einsatzliste die Geschwindigkeit wieder ein, dann kommen Einsätze.</template>
      <template v-else-if="step === 'wait'">Gleich geht der erste Einsatz ein. Er erscheint auf der Karte und in der Einsatzliste.</template>
      <template v-else-if="step === 'alarm'">Ein Einsatz wartet! Öffne ihn, hake dein Fahrzeug an und alarmiere es.</template>
      <template v-else>Dein Fahrzeug ist alarmiert. Bei einer Freiwilligen Feuerwehr fahren die Leute erst zur Wache, dann kannst du es auf der Karte verfolgen. Nach der Arbeit vor Ort bekommst du Credits.</template>
    </p>
    <button v-if="step === 'station' && !game.placing && fireStation" class="btn btn-primary" @click="place">Feuerwache bauen</button>
    <button v-else-if="step === 'build' && site && own.length === 1" class="btn btn-primary" :disabled="busy" @click="finish">Sofort fertigstellen</button>
    <button v-else-if="step === 'vehicle' && station" class="btn btn-primary" @click="game.dialog = { kind: 'building', id: station.id }">Wache öffnen</button>
    <button v-else-if="step === 'alarm' || step === 'work'" class="btn btn-primary" @click="openMission">Einsatz öffnen</button>
    <button class="btn btn-small" aria-label="Einführung beenden" @click="game.setTutorial(false)">Beenden</button>
  </section>
</template>

<style scoped>
.tutorial { display: flex; align-items: center; justify-content: center; flex-wrap: wrap; gap: 6px 12px; padding: 7px 12px; background: #17324d; color: #fff; }
.count { font-weight: 600; white-space: nowrap; }
p { max-width: 100ch; }
@media (max-width: 700px) { .tutorial { justify-content: flex-start; } p { order: 1; flex: 1 0 100%; } .count { margin-right: auto; } }
</style>
