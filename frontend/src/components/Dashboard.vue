<script setup lang="ts">
import { computed, provide, ref, watch } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { viewedPlayer } from '@/lib/api'
import { isRinging } from '@/lib/call'
import { useRinging } from '@/ringing'
import AaoDialog from './AaoDialog.vue'
import AccountDialog from './AccountDialog.vue'
import AllianceDialog from './AllianceDialog.vue'
import BuildDialog from './BuildDialog.vue'
import BuildingDialog from './BuildingDialog.vue'
import DialogOverlay from './DialogOverlay.vue'
import CallDialog from './CallDialog.vue'
import ChatPanel from './ChatPanel.vue'
import EventDialog from './EventDialog.vue'
import GraphicsDialog from './GraphicsDialog.vue'
import GraphicsReport from './GraphicsReport.vue'
import HelpDialog from './HelpDialog.vue'
import IntroDialog from './IntroDialog.vue'
import InboxDialog from './InboxDialog.vue'
import MajorDialog from './MajorDialog.vue'
import MapPanel from './MapPanel.vue'
import MissionDialog from './MissionDialog.vue'
import MissionList from './MissionList.vue'
import NoticeBar from './NoticeBar.vue'
import RadioPanel from './RadioPanel.vue'
import ReportDialog from './ReportDialog.vue'
import SettingsDialog from './SettingsDialog.vue'
import SetupDialog from './SetupDialog.vue'
import StartDialog from './StartDialog.vue'
import RankDialog from './RankDialog.vue'
import RankUpCard from './RankUpCard.vue'
import StatisticsDialog from './StatisticsDialog.vue'
import StationPanel from './StationPanel.vue'
import TopBar from './TopBar.vue'
import TutorialBar from './TutorialBar.vue'
import TourDialog from './TourDialog.vue'
import TransportDialog from './TransportDialog.vue'
import VehicleDialog from './VehicleDialog.vue'
import VehicleShop from './VehicleShop.vue'

/** Neue Panels brauchen hier nur einen Eintrag und einen Platz im Raster. */
const PANELS = [
  { key: 'map', label: 'Karte' },
  { key: 'missions', label: 'Einsätze' },
  { key: 'stations', label: 'Wachen' },
  { key: 'chat', label: 'Chat' },
  { key: 'radio', label: 'Funk' },
] as const

const game = useGame()
const guide = useGuide()
useRinging()
provide('dialogOverlay', DialogOverlay)
/** Neue Konten beantworten zuerst die Fragen zur Spielweise. */
const setup = computed(() => game.me?.settings.setup && !viewedPlayer)
/** Sichtbares Panel auf schmalen Bildschirmen. */
const tab = ref<(typeof PANELS)[number]['key']>('map')
/** Einsatzfenster, auch wenn darüber gerade ein Sprechwunsch aus diesem Einsatz bearbeitet wird. */
const missionId = computed(() =>
  game.dialog?.kind === 'mission' ? game.dialog.id
    : game.dialog?.kind === 'transport' ? game.dialog.missionId : undefined,
)
/** Ein noch nicht eingestufter Notruf öffnet statt des Einsatzfensters die Abfrage. */
const call = computed(() => {
  const mission = game.missions.get(missionId.value ?? 0)
  return isRinging(mission) ? mission : undefined
})
function closeMission() {
  if (game.dialog?.kind === 'mission') game.dialog = null
}
const buildAt = ref<{ lat: number; lon: number }>()

// Wird das Platzieren abgebrochen (z. B. Verbund verloren), verfällt auch die gewählte Stelle.
watch(() => game.placing, (placing) => {
  if (!placing) buildAt.value = undefined
})

// Karte zeigen, wenn dort etwas platziert oder zentriert werden soll.
watch([() => game.placing, () => game.focus], ([placing, focus], [, oldFocus]) => {
  if (placing || focus !== oldFocus) tab.value = 'map'
})
</script>

<template>
  <div class="dashboard">
    <p v-if="viewedPlayer" class="banner" role="status">Leseansicht: So sieht {{ game.me?.name }} das Spiel. Ändern kannst du hier nichts.</p>
    <p v-if="game.notice" class="banner" role="alert">
      {{ game.notice }}
      <button class="btn btn-small" @click="game.notice = ''">Schließen</button>
    </p>
    <NoticeBar />
    <TopBar />
    <TutorialBar v-if="guide.running || guide.lesson || guide.next" />
    <nav class="tabs" aria-label="Bereiche" :style="{ '--at': PANELS.findIndex((panel) => panel.key === tab), '--count': PANELS.length }">
      <button v-for="panel in PANELS" :key="panel.key" :data-guide="tab === panel.key ? undefined : `panel-${panel.key}`" :aria-current="tab === panel.key" @click="tab = panel.key">
        {{ panel.label }}
      </button>
    </nav>
    <main class="grid" :data-tab="tab">
      <MapPanel class="area-map" data-guide="map" @place="buildAt = $event" />
      <MissionList class="area-missions" data-guide="missions" />
      <StationPanel class="area-stations" data-guide="stations" />
      <ChatPanel class="area-chat" />
      <RadioPanel class="area-radio" data-guide="radio" />
    </main>

    <DialogOverlay />
    <RankUpCard />
    <SetupDialog v-if="setup" />
    <MajorDialog v-if="game.placing?.kind === 'major' && buildAt" :template="game.placing.template" :position="buildAt" @close="buildAt = undefined" />
    <BuildDialog v-else-if="game.placing?.kind === 'building' && buildAt" :type="game.placing.type" :alliance="game.placing.alliance" :position="buildAt" @close="buildAt = undefined" />
    <!-- Bleibt unter dem Sprechwunsch geöffnet, damit die angehakten Fahrzeuge erhalten bleiben. -->
    <CallDialog v-if="call" :key="`c${call.id}`" :mission="call" @close="closeMission" />
    <MissionDialog v-else-if="missionId !== undefined" :id="missionId" @close="closeMission" />
    <BuildingDialog v-if="game.dialog?.kind === 'building'" :id="game.dialog.id" :key="`b${game.dialog.id}`" :start="game.dialog.tab" @close="game.dialog = null" />
    <VehicleShop v-else-if="game.dialog?.kind === 'shop'" :id="game.dialog.id" :key="`s${game.dialog.id}`" @close="game.closeShop" />
    <TransportDialog v-else-if="game.dialog?.kind === 'transport'" :key="`t${game.dialog.id}`" :vehicle-id="game.dialog.id" @close="game.closeTransport" />
    <VehicleDialog v-else-if="game.dialog?.kind === 'vehicle'" :id="game.dialog.id" :key="`v${game.dialog.id}`" @close="game.closeVehicle" />
    <AaoDialog v-else-if="game.dialog?.kind === 'aao'" @close="game.dialog = null" />
    <AllianceDialog v-else-if="game.dialog?.kind === 'alliance'" :initial="game.dialog.tab" @close="game.dialog = null" />
    <HelpDialog v-else-if="game.dialog?.kind === 'help'" :initial="game.dialog.tab" @close="game.dialog = null" />
    <StartDialog v-else-if="game.dialog?.kind === 'start'" @close="game.dialog = null" />
    <IntroDialog v-else-if="game.dialog?.kind === 'intro'" @close="game.dialog = null" />
    <TourDialog v-else-if="game.dialog?.kind === 'tour'" :finished="game.dialog.finished" @close="game.dialog = null" />
    <EventDialog v-else-if="game.dialog?.kind === 'events'" @close="game.dialog = null" />
    <SettingsDialog v-else-if="game.dialog?.kind === 'settings'" @close="game.dialog = null" />
    <RankDialog v-else-if="game.dialog?.kind === 'ranks'" @close="game.dialog = null" />
    <StatisticsDialog v-else-if="game.dialog?.kind === 'statistics'" @close="game.dialog = null" />
    <GraphicsDialog v-else-if="game.dialog?.kind === 'graphics'" @close="game.dialog = null" />
    <GraphicsReport v-else-if="game.dialog?.kind === 'graphicsReport'" :target="{ userId: game.dialog.id }" :name="`Gestaltung von ${game.dialog.name}`" @close="game.dialog = null" />
    <ReportDialog v-else-if="game.dialog?.kind === 'report'" :id="game.dialog.id" :name="game.dialog.name" @close="game.dialog = null" />
    <InboxDialog v-else-if="game.dialog?.kind === 'inbox'" @close="game.dialog = null" />
    <AccountDialog v-else-if="game.dialog?.kind === 'account'" @close="game.dialog = null" />
  </div>
</template>

<style scoped>
.dashboard { display: flex; flex-direction: column; height: 100%; }
.grid {
  flex: 1; min-height: 0; display: grid; gap: 4px; padding: 4px; background: var(--brand-black);
  grid-template: 'map map missions' 3fr 'stations chat radio' 2fr / 1fr 1fr 1.05fr;
}
.grid > * { min-width: 0; min-height: 0; }
.area-map { grid-area: map; }
.area-missions { grid-area: missions; }
.area-stations { grid-area: stations; }
.area-chat { grid-area: chat; }
.area-radio { grid-area: radio; }
.banner { display: flex; justify-content: center; align-items: center; gap: 12px; padding: 6px 12px; background: var(--brand-red); color: #fff; font-weight: 600; }
.tabs { display: none; }

@media (max-width: 1199px) {
  .tabs { position: relative; display: flex; background: var(--surface-2); border-bottom: 1px solid var(--line); }
  .tabs::after { content: ''; position: absolute; left: 0; bottom: 0; width: calc(100% / var(--count)); height: 3px; background: var(--brand-red); transform: translateX(calc(100% * var(--at))); transition: transform var(--calm) var(--ease); }
  .tabs button { flex: 1; padding: 11px 4px; background: none; border: 0; color: var(--text-muted); transition: color var(--quick); }
  .tabs button[aria-current='true'] { color: #fff; font-weight: 600; }
  .grid { display: block; padding: 0; }
  .grid > * { display: none; }
  .grid[data-tab='map'] > .area-map { display: block; }
  .grid[data-tab='missions'] > .area-missions,
  .grid[data-tab='stations'] > .area-stations,
  .grid[data-tab='chat'] > .area-chat,
  .grid[data-tab='radio'] > .area-radio { display: flex; }
}
</style>
