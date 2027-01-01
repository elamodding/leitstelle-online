<script setup lang="ts">
import { computed, onBeforeUnmount, provide, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { takeApply } from '@/lib/application'
import { takeBrought } from '@/weeklyCode'
import { useGuide } from '@/guide'
import { useLayout } from '@/layout'
import { secondRole } from '@/lib/second'
import { useSites } from '@/lists'
import { useDeck } from '@/deck'
import { useSecond } from '@/second'
import { startBack, useBack } from '@/lib/back'
import { api, viewedPlayer } from '@/lib/api'
import { firstLook } from '@/creator'
import { reportLater } from '@/lib/device'
import { isRinging } from '@/lib/call'
import { WINDOWS, type Splitter } from '@/lib/layout'
import { mayShow, videoPlace } from '@/lib/videoWindow'
import { useRinging } from '@/ringing'
import AaoDialog from './AaoDialog.vue'
import AccountDialog from './AccountDialog.vue'
import AllianceEventDialog from './AllianceEventDialog.vue'
import AllianceDialog from './AllianceDialog.vue'
import BuildDialog from './BuildDialog.vue'
import BuildingDialog from './BuildingDialog.vue'
import CreatorAsk from './CreatorAsk.vue'
import CreatorDialog from './CreatorDialog.vue'
import CrewCallDialog from './CrewCallDialog.vue'
import DialogOverlay from './DialogOverlay.vue'
import CallDialog from './CallDialog.vue'
import ChatPanel from './ChatPanel.vue'
import CheerCard from './CheerCard.vue'
import DeviceAsk from './DeviceAsk.vue'
import DiscordAsk from './DiscordAsk.vue'
import DiscordRestoreAsk from './DiscordRestoreAsk.vue'
import EventDialog from './EventDialog.vue'
import GraphicsDialog from './GraphicsDialog.vue'
import SoundsDialog from './SoundsDialog.vue'
import GraphicsReport from './GraphicsReport.vue'
import PopupDialog from './PopupDialog.vue'
import PracticeDialog from './PracticeDialog.vue'
import GlobalSchools from './GlobalSchools.vue'
import GoalsDialog from './GoalsDialog.vue'
import HelpDialog from './HelpDialog.vue'
import IntroDialog from './IntroDialog.vue'
import InboxDialog from './InboxDialog.vue'
import MajorDialog from './MajorDialog.vue'
import LayoutDialog from './LayoutDialog.vue'
import MapPanel from './MapPanel.vue'
import MissionDialog from './MissionDialog.vue'
import MoveDialog from './MoveDialog.vue'
import { useMissionList } from '@/missionList'
import MissionList from './MissionList.vue'
import NavRail from './NavRail.vue'
import DiscordBar from './DiscordBar.vue'
import NoticeBar from './NoticeBar.vue'
import StagingCall from './StagingCall.vue'
import StagingNotice from './StagingNotice.vue'
import RadioPanel from './RadioPanel.vue'
import ApplicationDialog from './ApplicationDialog.vue'
import ReportDialog from './ReportDialog.vue'
import SettingsDialog from './SettingsDialog.vue'
import SetupDialog from './SetupDialog.vue'
import SocialBar from './SocialBar.vue'
import SocialDialog from './SocialDialog.vue'
import StagingCreate from './StagingCreate.vue'
import StagingDialog from './StagingDialog.vue'
import ContainerDialog from './ContainerDialog.vue'
import StartDialog from './StartDialog.vue'
import RankDialog from './RankDialog.vue'
import BoosterDialog from './BoosterDialog.vue'
import PlanDialog from './PlanDialog.vue'
import MissionBoardDialog from './MissionBoardDialog.vue'
import PlansDialog from './PlansDialog.vue'
import OwnMissionsDialog from './OwnMissionsDialog.vue'
import PossibleDialog from './PossibleDialog.vue'
import RecordsDialog from './RecordsDialog.vue'
import FriendsDialog from './FriendsDialog.vue'
import MedalDialog from './MedalDialog.vue'
import PlayerDialog from './PlayerDialog.vue'
import SiteDialog from './SiteDialog.vue'
import TakeoverConfirm from './TakeoverConfirm.vue'
import TakeoverDialog from './TakeoverDialog.vue'
import BankDialog from './BankDialog.vue'
import CentersDialog from './CentersDialog.vue'
import StaffingDialog from './StaffingDialog.vue'
import ClinicsDialog from './ClinicsDialog.vue'
import QuestDialog from './QuestDialog.vue'
import HolidayCatch from './HolidayCatch.vue'
import RewardDialog from './RewardDialog.vue'
import RunDialog from './RunDialog.vue'
import TempoDialog from './TempoDialog.vue'
import RankUpCard from './RankUpCard.vue'
import StatisticsDialog from './StatisticsDialog.vue'
import StationPanel from './StationPanel.vue'
import TopBar from './TopBar.vue'
import TutorialBar from './TutorialBar.vue'
import TourDialog from './TourDialog.vue'
import PatientDialog from './PatientDialog.vue'
import TransportDialog from './TransportDialog.vue'
import VehicleDialog from './VehicleDialog.vue'
import VehicleShop from './VehicleShop.vue'
import UiIcon from './UiIcon.vue'
import VideosDialog from './VideosDialog.vue'
import VideoWindow from './VideoWindow.vue'
import WindowFrame from './WindowFrame.vue'

/** Neue Fenster brauchen einen Eintrag in `lib/layout.ts` und ihren Inhalt unten im Raster. */
const PANELS = [{ key: 'map' as const, label: 'Karte' }, ...WINDOWS]
const panels = computed(() => PANELS.filter((p) => p.key === 'map' ? second.parts.map : layout.windows.includes(p.key)))

const game = useGame()
const guide = useGuide()
const layout = useLayout()
const second = useSecond()
if (!viewedPlayer && !secondRole) useDeck()
useRinging()
provide('dialogOverlay', DialogOverlay)
/** Ein beendetes Gespräch ist nach dem Schließen erledigt, ein laufendes wartet in der Leitung. */
function closeCrewCall() {
  if (game.crewCall?.state === 'DONE' || game.crewCall?.state === 'MISSED') game.crewCall = undefined
  game.dialog = null
}
/** Neue Konten beantworten zuerst die Fragen zur Spielweise. */
const setup = computed(() => game.me?.settings.setup && !viewedPlayer && !secondRole)
/** Sichtbares Panel auf schmalen Bildschirmen. */
const chosenTab = ref<(typeof PANELS)[number]['key']>('map')
const tab = computed({
  get: () => (panels.value.some((p) => p.key === chosenTab.value) ? chosenTab.value : panels.value[0]?.key ?? 'map'),
  set: (key) => (chosenTab.value = key),
})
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
  // Der Bauplatz steht schon fest, es fehlt nur noch die Bestätigung.
  else if ((placing.kind === 'building' || placing.kind === 'takeover') && placing.site) buildAt.value = { lat: placing.site.lat, lon: placing.site.lon }
})
const sites = useSites()
async function place(at: { lat: number; lon: number }) {
  const placing = game.placing
  if (placing?.kind !== 'building' || !placing.plan) return void (buildAt.value = at)
  game.placing = null
  const count = (sites.data?.filter((s) => s.typeId === placing.type.id).length ?? 0) + [...game.buildings.values()].filter((b) => !b.allianceId && b.typeId === placing.type.id).length
  if (await sites.change(() => api.planSite(placing.type.key, `${placing.type.name} ${count + 1}`, at.lat, at.lon))) game.toast('Bauplatz vorgemerkt. Klicke ihn auf der Karte an, um dort zu bauen.', 'success')
}
function closeBuild() {
  buildAt.value = undefined
  if ((game.placing?.kind === 'building' || game.placing?.kind === 'takeover') && game.placing.site) game.placing = null
}

// Karte zeigen, wenn dort etwas platziert oder zentriert werden soll.
watch(() => game.layerMenu, (open) => open && (tab.value = 'map'))
watch([() => game.placing, () => game.focus], ([placing, focus], [, oldFocus]) => {
  if (placing || focus !== oldFocus) tab.value = 'map'
})

/** `/?verbund=5` aus der Verbandswerbung öffnet die Beitrittsseite, sobald kein anderes Fenster offen ist. */
const invited = ref(Number(new URLSearchParams(location.search).get('verbund')) || undefined)
watch([() => setup.value || game.placing || game.dialog, () => game.me], ([occupied, me]) => {
  if (!invited.value || occupied || !me || viewedPlayer) return
  game.dialog = { kind: 'alliance', join: invited.value }
  invited.value = undefined
  history.replaceState(history.state, '', location.pathname)
}, { immediate: true })

/** Der Knopf unter dem Wochencode auf Discord führt mit `/?wochencode=…` hierher. */
watch([() => setup.value || game.me?.settings.tutorial || game.me?.practice || game.me?.session || game.placing || game.dialog || invited.value, () => game.me, () => game.world.discord?.open], ([occupied, me]) => {
  const code = !occupied && me && !viewedPlayer && !secondRole && takeBrought(game.world.discord)
  if (!code) return
  if (game.world.discord?.code) game.dialog = { kind: 'rewards', code }
  else game.toast('Zurzeit gibt es keinen Wochencode.')
}, { immediate: true })

/** Der Link `/?bewerben` öffnet die Bewerbung für das Team. */
watch([() => setup.value || game.me?.settings.tutorial || game.me?.practice || game.me?.session || game.placing || game.dialog || invited.value, () => game.me], ([occupied, me]) => {
  if (!occupied && me && !viewedPlayer && !secondRole && takeApply()) game.dialog = { kind: 'application' }
}, { immediate: true })

/** Höchstens eine Frage je Öffnen der Seite: nach technischen Daten, einem Creator-Code oder Discord. Ob und wie oft, zählt der Server. */
const question = ref<{ kind: 'deviceAsk'; team: boolean } | { kind: 'creatorAsk' | 'discordAsk' | 'discordRestoreAsk' }>()
async function askDevice(onlyTeam = false) {
  const reply = game.has('deviceData') ? await api.askDevice(onlyTeam).catch(() => undefined) : undefined
  return reply?.ask ? { kind: 'deviceAsk' as const, team: reply.team } : undefined
}
async function nextQuestion() {
  const device = await askDevice()
  if (device) return device
  if (game.config?.creatorCodes && (await api.askCreator().catch(() => undefined))?.ask) return { kind: 'creatorAsk' as const }
  const discord = await api.askDiscord().catch(() => undefined)
  return discord?.ask ? { kind: 'discordAsk' as const } : discord?.restore ? { kind: 'discordRestoreAsk' as const } : undefined
}
/** Fragt nacheinander, damit keine Antwort eine andere verdrängt. */
let asking = false
async function findQuestion() {
  if (asking) return
  asking = true
  while (!question.value) {
    if (firstLook()) question.value = await nextQuestion()
    else if (game.deviceQuestion) {
      game.deviceQuestion = false
      question.value = await askDevice(true)
    } else break
  }
  asking = false
}
watch([() => setup.value || game.me?.settings.tutorial || game.me?.practice || game.me?.session || game.placing || game.dialog || invited.value, () => game.me, () => game.deviceQuestion], async ([occupied, me]) => {
  if (occupied || !me || viewedPlayer || secondRole) return
  await findQuestion()
  // Hat sich inzwischen ein anderes Fenster geöffnet, wartet die Frage, bis es zu ist.
  if (!question.value || game.dialog || game.placing) return
  game.dialog = question.value
  question.value = undefined
}, { immediate: true })

if (!viewedPlayer && !secondRole) onBeforeUnmount(reportLater(() => (game.me?.session ? undefined : game.me?.id)))

const menu = ref(false)
onBeforeUnmount(startBack())
useBack(() => menu.value, () => (menu.value = false))
useBack(() => game.layerMenu, () => (game.layerMenu = false))
useBack(() => !!game.placing && !game.me?.practice, () => (game.placing = null))
const reload = () => location.reload()
const stage = useTemplateRef<HTMLElement>('stage')
const observer = new ResizeObserver(([entry]) => {
  if (entry) layout.stage = { width: entry.contentRect.width, height: entry.contentRect.height }
})
watch(stage, (element) => {
  observer.disconnect()
  if (element) observer.observe(element)
}, { flush: 'post' })
onBeforeUnmount(() => observer.disconnect())

const mapStyle = computed(() => {
  const { x, y, width, height } = layout.arrangement.map
  return layout.wide ? { left: `${x}px`, top: `${y}px`, width: `${width}px`, height: `${height}px` } : undefined
})
const boxStyle = (r: { x: number; y: number; width: number; height: number }) => ({ left: `${r.x}px`, top: `${r.y}px`, width: `${r.width}px`, height: `${r.height}px` })

/** Während ein Griff gezogen wird, folgen die Fenster ohne Verzögerung. */
const sizing = ref(false)
function startSizing(splitter: Splitter, event: PointerEvent) {
  const handle = event.currentTarget as HTMLElement
  handle.setPointerCapture(event.pointerId)
  const from = layout.layout
  const at = splitter.vertical ? event.clientX : event.clientY
  sizing.value = true
  const onMove = (e: PointerEvent) => layout.resizeFrom(from, splitter, (splitter.vertical ? e.clientX : e.clientY) - at)
  const end = () => {
    sizing.value = false
    handle.removeEventListener('pointermove', onMove)
    handle.removeEventListener('lostpointercapture', end)
  }
  handle.addEventListener('pointermove', onMove)
  handle.addEventListener('lostpointercapture', end)
}
const KEY_STEP = 20
function sizeByKey(splitter: Splitter, event: KeyboardEvent) {
  const delta = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -1, ArrowDown: 1 }[event.key]
  const fits = splitter.vertical === (event.key === 'ArrowLeft' || event.key === 'ArrowRight')
  if (!delta || !fits) return
  event.preventDefault()
  layout.resizeFrom(layout.layout, splitter, delta * KEY_STEP)
}

const splitterLabel = (s: Splitter) => {
  if (!s.pair) return { left: 'Breite der linken Spalte', right: 'Breite der rechten Spalte', bottom: 'Höhe der unteren Reihe' }[s.zone]
  const [a, b] = s.pair.map((key) => WINDOWS.find((w) => w.key === key)?.label)
  return `Grenze zwischen ${a} und ${b}`
}
/** Lage des Griffs in Prozent der ganzen Fläche. */
const splitterValue = (s: Splitter) => Math.round(100 * (s.vertical ? s.rect.x / layout.stage.width : s.rect.y / layout.stage.height))

/** Neue Nachrichten, während der Chat eingeklappt ist. */
const chatSeen = ref(0)
const lastChat = computed(() => game.shownChat.at(-1)?.id ?? 0)
const chatHidden = computed(() => layout.wide ? layout.isCollapsed('chat') : tab.value !== 'chat')
watch([chatHidden, lastChat], ([hidden, last], [wasHidden]) => {
  if (!hidden || !wasHidden) chatSeen.value = last
}, { immediate: true })
const chatNew = computed(() => game.shownChat.filter((m) => m.id > chatSeen.value && !game.isMine(m)).length)
/** Offene Sprechwünsche, damit sie auch bei eingeklapptem Funk auffallen. */
const calling = computed(() => game.radio.filter((m) => m.status === 5 && !m.handled && game.isMine(m) && (!!m.request || (game.findVehicle(m.vehicleId)?.status ?? 0) !== 6)).length)
const list = useMissionList()
const videoAllowed = computed(() => mayShow(videoPlace.value.source, !!game.world.video, game.has, !viewedPlayer))
/** Ein anderes Video fängt frisch an, ohne Fehler oder Seitenverhältnis des vorigen. */
const videoKey = computed(() => { const s = videoPlace.value.source; return s.kind === 'TEAM' ? s.kind : s.id })
const badges = computed<Partial<Record<string, number>>>(() => ({
  chat: chatHidden.value ? chatNew.value : 0,
  radio: calling.value,
  missions: [...game.missions.values()].filter((m) => !m.major && game.isMine({ userId: m.ownerId }) && !m.vehicleIds.length && !list.hidden.has(m.id)).length,
}))
</script>

<template>
  <div class="dashboard">
    <p v-if="viewedPlayer" class="banner" role="status">Leseansicht: So sieht {{ game.me?.name }} das Spiel. Ändern kannst du hier nichts.</p>
    <p v-if="game.notice" class="banner" role="alert">
      {{ game.notice }}
      <button class="btn btn-small" @click="game.notice = ''">Schließen</button>
    </p>
    <p v-if="second.orphan" class="banner update" role="status">
      Das Hauptfenster ist geschlossen.
      <a class="btn btn-small" href="/">Hier weiterspielen</a>
    </p>
    <template v-if="!secondRole"><NoticeBar /><StagingNotice /><DiscordBar /></template>
    <HolidayCatch v-if="game.holiday?.catchSeconds && !secondRole" />
    <SocialBar v-if="game.me?.session && !viewedPlayer" :session="game.me.session" />
    <p v-if="game.outdated" class="banner update" role="status">
      Das Spiel wurde aktualisiert.
      <button class="btn btn-small" @click="reload">Neu laden</button>
    </p>
    <TopBar v-if="!secondRole" v-model:open="menu" />
    <TutorialBar v-if="!secondRole && (guide.running || guide.lesson || guide.next || (game.me?.practice && !viewedPlayer))" />
    <div class="middle" :class="{ mirrored: layout.layout.menu === 'right', alone: secondRole }">
      <NavRail v-if="!secondRole" v-model:open="menu" />
      <main ref="stage" class="stage" :class="{ sizing }" :data-tab="tab">
        <div v-if="second.parts.map" class="map-place" :style="mapStyle"><MapPanel data-guide="map" @place="place" /></div>
        <WindowFrame name="missions" class="area-missions" :badge="badges.missions"><MissionList data-guide="missions" /></WindowFrame>
        <WindowFrame name="stations" class="area-stations"><StationPanel data-guide="stations" /></WindowFrame>
        <WindowFrame name="radio" class="area-radio" :badge="badges.radio"><RadioPanel data-guide="radio" /></WindowFrame>
        <WindowFrame name="chat" class="area-chat" :badge="badges.chat"><ChatPanel /></WindowFrame>
        <template v-if="layout.wide && !layout.fixed">
          <div
            v-for="s in layout.arrangement.splitters" :key="s.id" class="splitter" :class="{ vertical: s.vertical }" :style="boxStyle(s.rect)"
            role="separator" tabindex="0" :aria-orientation="s.vertical ? 'vertical' : 'horizontal'" :aria-label="splitterLabel(s)" aria-valuemin="0" aria-valuemax="100" :aria-valuenow="splitterValue(s)" title="Ziehen oder mit den Pfeiltasten verschieben"
            @pointerdown.prevent="startSizing(s, $event)" @keydown="sizeByKey(s, $event)"
          />
          <template v-if="layout.drag">
            <div v-if="layout.preview" class="preview" :style="boxStyle(layout.preview)" />
            <div class="ghost" :style="{ left: `${layout.drag.x}px`, top: `${layout.drag.y}px` }">{{ layout.drag.target ? 'Hier einrasten' : 'Frei ablegen' }}</div>
          </template>
        </template>
      </main>
    </div>
    <nav v-if="panels.length > 1" class="tabs" aria-label="Bereiche">
      <button v-for="panel in panels" :key="panel.key" :data-guide="tab === panel.key ? undefined : `panel-${panel.key}`" :aria-current="tab === panel.key" @click="tab = panel.key">
        <UiIcon :name="panel.key" :size="21" /><span>{{ panel.label }}</span>
        <b v-if="badges[panel.key] && tab !== panel.key" :aria-label="`${badges[panel.key]} offen`">{{ badges[panel.key] }}</b>
      </button>
    </nav>

    <VideoWindow v-if="!secondRole && videoPlace.open && videoAllowed" :key="videoKey" />
    <!-- Erst nach dem Einrichten, und nicht mitten im Aussuchen eines Platzes auf der Karte. -->
    <PopupDialog v-if="game.popup && !secondRole && !viewedPlayer && !setup && !game.placing && !guide.running" :key="`n${game.popup.id}/${game.popup.round}`" :popup="game.popup" :send="(answer) => game.answerPopup(game.popup!, answer)" @close="game.popup && game.closePopup(game.popup)" />
    <StagingCall v-else-if="!secondRole && !viewedPlayer && !setup && !game.placing && !game.dialog && !invited && !guide.running && !guide.lesson" />
    <DialogOverlay />
    <template v-if="!secondRole"><RankUpCard /><CheerCard /></template>
    <SetupDialog v-if="setup" />
    <MajorDialog v-if="game.placing?.kind === 'major' && buildAt" :template="game.placing.template" :position="buildAt" @close="buildAt = undefined" />
    <AllianceEventDialog v-else-if="game.placing?.kind === 'event' && buildAt" :plan="game.placing" :position="buildAt" @close="buildAt = undefined" />
    <TakeoverConfirm v-else-if="game.placing?.kind === 'takeover' && buildAt" :position="buildAt" @close="closeBuild" />
    <StagingCreate v-else-if="game.placing?.kind === 'staging' && buildAt" :position="buildAt" @close="buildAt = undefined" />
    <MoveDialog v-else-if="game.placing?.kind === 'move' && buildAt" :building="game.placing.building" :position="buildAt" @close="buildAt = undefined" />
    <BuildDialog v-else-if="game.placing?.kind === 'building' && buildAt" :type="game.placing.type" :alliance="game.placing.alliance" :position="buildAt" :site="game.placing.site?.id" @close="closeBuild" />
    <!-- Bleibt unter dem Sprechwunsch geöffnet, damit die angehakten Fahrzeuge erhalten bleiben. -->
    <CallDialog v-if="call" :key="`c${call.id}`" :mission="call" @close="closeMission" />
    <MissionDialog v-else-if="missionId !== undefined" :id="missionId" @close="closeMission" />
    <BuildingDialog v-if="game.dialog?.kind === 'building'" :id="game.dialog.id" :key="`b${game.dialog.id}`" :start="game.dialog.tab" @close="game.dialog = null" />
    <VehicleShop v-else-if="game.dialog?.kind === 'shop'" :id="game.dialog.id" :key="`s${game.dialog.id}`" @close="game.closeShop" />
    <PatientDialog v-else-if="game.dialog?.kind === 'patient'" :id="game.dialog.id" :key="`p${game.dialog.id}`" :mission-id="game.dialog.missionId" @close="game.closePatient" />
    <TransportDialog v-else-if="game.dialog?.kind === 'transport'" :key="`t${game.dialog.id}`" :vehicle-id="game.dialog.id" @close="game.closeTransport" />
    <VehicleDialog v-else-if="game.dialog?.kind === 'vehicle'" :id="game.dialog.id" :key="`v${game.dialog.id}`" @close="game.closeVehicle" />
    <CrewCallDialog v-else-if="game.dialog?.kind === 'crewCall' && game.crewCall" :key="`c${game.crewCall.id}`" :call="game.crewCall" @close="closeCrewCall" />
    <TakeoverDialog v-else-if="game.dialog?.kind === 'takeover'" @close="game.dialog?.kind === 'takeover' && (game.dialog = null)" />
    <SiteDialog v-else-if="game.dialog?.kind === 'site'" :id="game.dialog.id" :key="`e${game.dialog.id}`" @close="game.dialog = null" />
    <StaffingDialog v-else-if="game.dialog?.kind === 'staffing'" @close="game.dialog = null" />
    <CentersDialog v-else-if="game.dialog?.kind === 'centers'" @close="game.dialog = null" />
    <ClinicsDialog v-else-if="game.dialog?.kind === 'clinics'" @close="game.dialog = null" />
    <BankDialog v-else-if="game.dialog?.kind === 'bank'" @close="game.dialog = null" />
    <StagingDialog v-else-if="game.dialog?.kind === 'staging'" :id="game.dialog.id" :key="`a${game.dialog.id}`" @close="game.dialog = null" />
    <ContainerDialog v-else-if="game.dialog?.kind === 'container'" :id="game.dialog.id" :key="`d${game.dialog.id}`" @close="game.dialog = null" />
    <AaoDialog v-else-if="game.dialog?.kind === 'aao'" @close="game.dialog = null" />
    <AllianceDialog v-else-if="game.dialog?.kind === 'alliance'" :initial="game.dialog.tab" :join="game.dialog.join" @close="game.dialog = null" />
    <HelpDialog v-else-if="game.dialog?.kind === 'help'" :initial="game.dialog.tab" @close="game.dialog = null" />
    <StartDialog v-else-if="game.dialog?.kind === 'start'" @close="game.dialog = null" />
    <IntroDialog v-else-if="game.dialog?.kind === 'intro'" @close="game.dialog = null" />
    <TourDialog v-else-if="game.dialog?.kind === 'tour'" :finished="game.dialog.finished" @close="game.dialog = null" />
    <PracticeDialog v-else-if="game.dialog?.kind === 'practice'" :finished="game.dialog.finished" @close="game.dialog = null" />
    <GoalsDialog v-else-if="game.dialog?.kind === 'goals'" @close="game.dialog = null" />
    <EventDialog v-else-if="game.dialog?.kind === 'events'" @close="game.dialog = null" />
    <BoosterDialog v-else-if="game.dialog?.kind === 'boosters'" @close="game.dialog = null" />
    <CreatorDialog v-else-if="game.dialog?.kind === 'creator'" @close="game.dialog = null" />
    <SocialDialog v-else-if="game.dialog?.kind === 'social'" @close="game.dialog = null" />
    <DiscordAsk v-else-if="game.dialog?.kind === 'discordAsk'" @close="game.dialog = null" />
    <DiscordRestoreAsk v-else-if="game.dialog?.kind === 'discordRestoreAsk'" @close="game.dialog = null" />
    <DeviceAsk v-else-if="game.dialog?.kind === 'deviceAsk'" :team="game.dialog.team" @close="game.dialog = null" />
    <CreatorAsk v-else-if="game.dialog?.kind === 'creatorAsk'" @close="game.dialog = null" />
    <MissionBoardDialog v-else-if="game.dialog?.kind === 'missionBoard'" :id="game.dialog.id" :key="game.dialog.id" @close="game.dialog?.kind === 'missionBoard' && (game.dialog = null)" />
    <PlansDialog v-else-if="game.dialog?.kind === 'plans'" :start="game.dialog.id" @close="game.dialog?.kind === 'plans' && (game.dialog = null)" />
    <PlanDialog v-else-if="game.dialog?.kind === 'plan'" :start="game.dialog.tab" @close="game.dialog?.kind === 'plan' && (game.dialog = null)" />
    <OwnMissionsDialog v-else-if="game.dialog?.kind === 'ownMissions'" @close="game.dialog = null" />
    <RecordsDialog v-else-if="game.dialog?.kind === 'records'" :key="game.dialog.id ?? 0" :start="game.dialog.id" @close="game.dialog = null" />
    <PossibleDialog v-else-if="game.dialog?.kind === 'possible'" @close="game.dialog = null" />
    <PlayerDialog v-else-if="game.dialog?.kind === 'player'" :id="game.dialog.id" @close="game.dialog = null" />
    <MedalDialog v-else-if="game.dialog?.kind === 'medals'" @close="game.dialog = null" />
    <FriendsDialog v-else-if="game.dialog?.kind === 'friends'" @close="game.dialog = null" />
    <QuestDialog v-else-if="game.dialog?.kind === 'quests'" @close="game.dialog = null" />
    <RewardDialog v-else-if="game.dialog?.kind === 'rewards'" :code="game.dialog.code" @close="game.dialog = null" />
    <TempoDialog v-else-if="game.dialog?.kind === 'tempo'" @close="game.dialog = null" />
    <RunDialog v-else-if="game.dialog?.kind === 'run'" @close="game.dialog = null" />
    <LayoutDialog v-else-if="game.dialog?.kind === 'layout'" @close="game.dialog = null" />
    <SettingsDialog v-else-if="game.dialog?.kind === 'settings'" :tab="game.dialog.tab" @close="game.dialog = null" />
    <RankDialog v-else-if="game.dialog?.kind === 'ranks'" @close="game.dialog = null" />
    <GlobalSchools v-else-if="game.dialog?.kind === 'globalSchools'" :start="game.dialog.id" @close="game.dialog = null" />
    <StatisticsDialog v-else-if="game.dialog?.kind === 'statistics'" :start="game.dialog.tab" @close="game.dialog = null" />
    <GraphicsDialog v-else-if="game.dialog?.kind === 'graphics'" @close="game.dialog = null" />
    <VideosDialog v-else-if="game.dialog?.kind === 'videos'" @close="game.dialog = null" />
    <SoundsDialog v-else-if="game.dialog?.kind === 'sounds'" @close="game.dialog = null" />
    <GraphicsReport v-else-if="game.dialog?.kind === 'graphicsReport'" :target="{ userId: game.dialog.id }" :name="`Gestaltung von ${game.dialog.name}`" @close="game.dialog = null" />
    <ReportDialog v-else-if="game.dialog?.kind === 'report'" :id="game.dialog.id" :name="game.dialog.name" @close="game.dialog = null" />
    <ApplicationDialog v-else-if="game.dialog?.kind === 'application'" @close="game.dialog = null" />
    <InboxDialog v-else-if="game.dialog?.kind === 'inbox'" @close="game.dialog = null" />
    <AccountDialog v-else-if="game.dialog?.kind === 'account'" @close="game.dialog = null" />
  </div>
</template>

<style scoped>
.dashboard { display: flex; flex-direction: column; height: 100%; }
.middle { position: relative; display: flex; flex: 1; min-height: 0; }
.stage { position: relative; flex: 1; min-width: 0; min-height: 0; }
.banner { display: flex; justify-content: center; align-items: center; gap: 12px; padding: 6px 12px; background: var(--brand-red); color: #fff; font-weight: 600; }
.update { background: var(--surface-3); }
.tabs { display: none; }

@media (min-width: 1200px) {
  .stage { margin: 6px 6px 6px 0; }
  .alone .stage { margin: 6px; }
  .mirrored { flex-direction: row-reverse; }
  .mirrored .stage { margin: 6px 0 6px 6px; }
  /* Untermenüs klappen zur Karte hin auf. */
  .mirrored :deep(.alliance ul) { left: auto; right: calc(100% + 6px); }
  .map-place { position: absolute; overflow: hidden; border: 1px solid var(--line); }
  .sizing > * { transition: none !important; }
  .splitter { position: absolute; z-index: 1100; cursor: row-resize; touch-action: none; }
  .splitter.vertical { cursor: col-resize; }
  .splitter::after { content: ''; position: absolute; inset: 0; margin: auto; width: 44px; height: 4px; border-radius: 2px; background: var(--accent); opacity: 0; transition: opacity var(--quick); }
  .splitter.vertical::after { width: 4px; height: 44px; }
  .splitter:hover::after, .splitter:focus-visible::after, .sizing .splitter:active::after { opacity: 1; }
  .splitter:focus-visible { outline: none; }
  .preview { position: absolute; z-index: 1250; border: 2px dashed var(--accent); border-radius: var(--radius-large); background: color-mix(in srgb, var(--accent) 22%, transparent); pointer-events: none; transition: all var(--quick); }
  .ghost { position: absolute; z-index: 1260; translate: 14px 14px; padding: 6px 12px; border-radius: var(--radius); background: var(--accent-strong); color: #fff; font-weight: 600; white-space: nowrap; pointer-events: none; }
}
@media (min-width: 1200px) and (max-height: 700px) { .mirrored :deep(.alliance ul) { right: 98px; } }
@media (max-width: 1199px) {
  .stage > * { display: none; height: 100%; }
  .stage[data-tab='map'] > .map-place, .stage[data-tab='missions'] > .area-missions, .stage[data-tab='stations'] > .area-stations,
  .stage[data-tab='chat'] > .area-chat, .stage[data-tab='radio'] > .area-radio { display: block; }
  .tabs { display: flex; flex: none; padding: 4px 6px max(4px, env(safe-area-inset-bottom)); background: var(--surface-1); border-top: 1px solid var(--line); }
  .tabs button { position: relative; display: grid; flex: 1; justify-items: center; gap: 2px; padding: 6px 2px; background: none; border: 0; border-radius: var(--radius); color: var(--text-muted); font-size: 12px; transition: color var(--quick), background-color var(--quick); }
  .tabs button[aria-current='true'] { background: var(--surface-3); color: #fff; font-weight: 600; }
  .tabs b { position: absolute; top: 3px; left: calc(50% + 7px); min-width: 17px; padding: 0 4px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 11px; line-height: 17px; }
}
</style>
