<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { viewedPlayer } from '@/lib/api'
import { canClaim } from '@/lib/events'
import { readyRewards } from '@/lib/rewards'
import { useBoard } from '@/board'
import { useFriends } from '@/friends'
import { useBank, useClinics, usePlans } from '@/lists'
import { secondMode, secondRole } from '@/lib/second'
import { hideVideo, mayShow, videoPlace } from '@/lib/videoWindow'
import { useQuests } from '@/quests'
import { useSecond } from '@/second'
import { loadSubsites, subsites } from '@/subsites'
import { codeOpen, discordCredits, offerFor } from '@/weeklyCode'
import { formatNumber } from '@/lib/format'
import NavGroup from './NavGroup.vue'
import UiIcon from './UiIcon.vue'

/** Hauptmenü: am großen Bildschirm eine Leiste am linken Rand, sonst eine Liste unter „Menü“. */
const open = defineModel<boolean>('open', { required: true })
const game = useGame()
const guide = useGuide()
const quests = useQuests()
const board = useBoard()
const friends = useFriends()
const bank = useBank()
const clinics = useClinics()
const plans = usePlans()
/** Wer etwas zugesagt hat, findet es auch in der einfachen Ansicht sofort. */
const planned = computed(() => !!plans.data?.plans.some((p) => p.accepted))
const offers = computed(() => plans.data?.plans.filter((p) => !p.accepted).length ?? 0)
const center = computed(() => [...game.buildings.values()].some((b) => b.control && b.userId === game.me?.id))
const hospital = computed(() => [...game.buildings.values()].some((b) => b.beds > 0))
const second = useSecond()
/** Einfache Ansicht: Seltenes steckt hinter „Mehr“. Lektionen, die dorthin zeigen, klappen es auf. */
const more = ref(false)
const all = computed(() => !game.simple || more.value || guide.lesson?.key === 'aao' || guide.lesson?.key === 'alliance')
/** Läuft das Video-Fenster, und gibt es überhaupt etwas dafür? */
const videoOpen = computed(() => !secondRole && videoPlace.value.open && mayShow(videoPlace.value.source, !!game.world.video, game.has, !viewedPlayer))
const videoChoice = computed(() => !secondRole && (!!game.world.video || (!viewedPlayer && (game.has('playerVideos') || game.has('youtubeVideos')))))
const staff = computed(() => !viewedPlayer && game.me !== undefined && game.me.role !== 'PLAYER')
/** Belohnungen, die bereitliegen. */
const ready = computed(() => readyRewards(game.world.rewards, game.now))
/** Booster, die sich angesammelt haben. */
const stock = computed(() => game.world.rewards.boosters.length)
/** In einer temporären Sitzung geht nur das Spielen selbst, Belohnungen und Ähnliches gehören zum eigenen Account. */
const own = computed(() => !game.me?.session)
/** Bewerbungen, die auf eine Entscheidung warten. Ohne Verbund zählen die Einladungen. */
const pending = computed(() => (game.alliance
  ? (game.can('MEMBERS') ? game.alliance.requests.filter((r) => r.kind === 'APPLICATION').length : 0) + board.open
  : game.allianceRequests.filter((r) => r.kind === 'INVITATION').length))
/** Solange auf Discord noch Credits warten, steht der Weg dorthin gut sichtbar in der Leiste. */
const discord = computed(() => {
  const offer = offerFor(game.me, game.world.discord, !!viewedPlayer)
  return offer?.open || codeOpen(offer) ? offer : undefined
})
const rewards = computed(() => game.world.events.filter((e) => canClaim(e)).length)
const hasRewards = computed(() => (own.value && (game.world.events.length > 0 || game.has('dailyRewards') || game.world.rewards.specials.length > 0 || !!game.world.discord?.code || game.world.rewards.boostersEnabled)) || game.world.creator)

/** Ungelesene Post und Freundschaftsanfragen. */
const contacts = computed(() => (own.value ? game.inboxUnread : 0) + friends.incoming)
const hasContacts = computed(() => own.value || friends.available || (game.has('onlineList') && !viewedPlayer))
/** Wer schon im Team ist, muss sich nicht bewerben. */
const applying = computed(() => own.value && !staff.value && game.has('teamApplications') && !viewedPlayer)
const hasSites = computed(() => applying.value || !!(subsites.value.forum || subsites.value.wiki || subsites.value.news || subsites.value.donation))

/** Aufgeklapptes Menü, immer nur eines. */
type Group = 'planning' | 'stations' | 'rewards' | 'community' | 'help' | 'settings'
const group = ref<Group>()
const toggle = (key: Group) => (now: boolean) => {
  group.value = now ? key : undefined
  // Beide klappen an derselben Stelle auf.
  if (now) game.layerMenu = false
}
watch(open, (now) => now || (group.value = undefined))

function choose(event: MouseEvent) {
  if ((event.target as Element).closest('.more')) return
  // Der gewählte Punkt verschwindet gleich. Nach dem Schließen des Fensters geht es beim Menü weiter.
  ;(event.target as Element).closest('.panel')?.parentElement?.querySelector<HTMLElement>('.more')?.focus()
  open.value = false
  group.value = undefined
}
function shut() {
  open.value = false
  document.querySelector<HTMLElement>('.menu-toggle')?.focus()
}
function outside(event: MouseEvent) {
  if ((event.target as Element).closest('.rail, .menu-toggle')) return
  open.value = false
  group.value = undefined
}
onMounted(() => { document.addEventListener('click', outside); loadSubsites() })
onBeforeUnmount(() => document.removeEventListener('click', outside))
</script>

<template>
  <nav id="menu" class="rail" :class="{ open }" aria-label="Hauptmenü" @click="choose" @keydown.esc="open = false">
    <button type="button" class="item shut" @click.stop="shut"><UiIcon name="close" :size="20" /><span>Menü schließen</span></button>
    <button v-if="second.parts.map" class="item" data-guide="layers" title="Wachen, Grenzen, Abdeckung und mehr auf der Karte ein- und ausblenden" :aria-expanded="game.layerMenu" @click="game.layerMenu = !game.layerMenu"><UiIcon name="map" :size="20" /><span>Ebenen</span></button>
    <NavGroup v-if="all || game.aao.length || planned" icon="missions" label="Planung" guide="nav-planning" :count="offers" counted="neue Aufträge" :open="group === 'planning'" @update:open="toggle('planning')($event)">
      <button class="item" data-guide="aao-open" title="Alarm- und Ausrückeordnung bearbeiten" @click="game.dialog = { kind: 'aao' }"><UiIcon name="bell" :size="20" /><span>AAO</span></button>
      <button
      v-if="!viewedPlayer && plans.available" class="item" title="Aufträge mit festem Beginn annehmen und Fahrzeuge einteilen"
      :aria-label="offers ? `Aufträge, ${offers} neue` : 'Aufträge'" @click="game.dialog = { kind: 'plans' }"
    >
      <UiIcon name="calendar" :size="20" /><span>Aufträge</span><b v-if="offers">{{ offers }}</b>
    </button>
      <button v-if="!viewedPlayer && (game.has('patrols') || game.has('checkpoints') || game.has('exercises'))" class="item" title="Streifenfahrten, Kontrollstellen und Übungen" @click="game.dialog = { kind: 'plan' }"><UiIcon name="flag" :size="20" /><span>Streifen und Übungen</span></button>
      <button v-if="!viewedPlayer" class="item" title="Alle Einsätze und was dir dafür noch fehlt" @click="game.dialog = { kind: 'possible' }"><UiIcon name="target" :size="20" /><span>Mögliche Einsätze</span></button>
      <button v-if="!viewedPlayer" class="item" title="Was bei deinen beendeten Einsätzen wann geschah" @click="game.dialog = { kind: 'records' }"><UiIcon name="rules" :size="20" /><span>Einsatzberichte</span></button>
      <button v-if="own && game.has('ownMissions') && !viewedPlayer && !game.me?.practice" class="item" title="Einsätze selbst bauen und aus der Galerie übernehmen" @click="game.dialog = { kind: 'ownMissions' }"><UiIcon name="plus" :size="20" /><span>Eigene Einsätze</span></button>
    </NavGroup>
    <NavGroup v-if="all" icon="stations" label="Wachen" :open="group === 'stations'" @update:open="toggle('stations')($event)">
      <button v-if="own && game.buildings.size && !viewedPlayer" class="item" title="Personal aller Wachen: wo noch Leute oder Ausbildungen fehlen" @click="game.dialog = { kind: 'staffing' }"><UiIcon name="stations" :size="20" /><span>Wachenübersicht</span></button>
      <button v-if="own && center && !viewedPlayer && !game.me?.session" class="item" title="Disponenten, Regeln und Statistik deiner Leitstellen" @click="game.dialog = { kind: 'centers' }"><UiIcon name="radio" :size="20" /><span>Leitstellen</span></button>
      <button v-if="own && clinics.available && hospital" class="item" title="Wie es in deinen Krankenhäusern läuft" @click="game.dialog = { kind: 'clinics' }"><UiIcon name="stations" :size="20" /><span>Kliniken</span></button>
      <button v-if="own && game.world.globalSchools.length && !viewedPlayer && !game.me?.practice" class="item" title="Schulen für alle Spieler, Lehrgänge beginnen von selbst" @click="game.dialog = { kind: 'globalSchools' }"><UiIcon name="school" :size="20" /><span>Schulen</span></button>
      <button v-if="own && bank.available" class="item" title="Kredit aufnehmen oder zurückzahlen" @click="game.dialog = { kind: 'bank' }"><UiIcon name="coins" :size="20" /><span>Bank</span></button>
      <button class="item" title="Einsätze, Verdienst, Hilfsfrist und Rangliste" @click="game.dialog = { kind: 'statistics' }"><UiIcon name="chart" :size="20" /><span>Statistik</span></button>
    </NavGroup>
    <NavGroup v-if="hasRewards || quests.available" icon="gift" label="Belohnungen" :count="ready + rewards + (quests.available ? quests.ready : 0)" counted="bereit" :highlight="game.runningEvents.length > 0" :open="group === 'rewards'" @update:open="toggle('rewards')($event)">
      <button
      v-if="quests.available" class="item" title="Tägliche, wöchentliche und monatliche Missionen"
      :aria-label="quests.ready ? `Missionen, ${quests.ready} geschafft` : 'Missionen'" @click="game.dialog = { kind: 'quests' }"
    >
      <UiIcon name="target" :size="20" /><span>Missionen</span><b v-if="quests.ready">{{ quests.ready }}</b>
    </button>
      <button
        v-if="own && (game.has('dailyRewards') || game.world.rewards.specials.length || game.world.discord?.code)" class="item" title="Tägliche und besondere Belohnungen"
        :aria-label="ready ? `Boni, ${ready} bereit` : 'Boni'" @click="game.dialog = { kind: 'rewards' }"
      >
        <UiIcon name="calendar" :size="20" /><span>Boni</span><b v-if="ready">{{ ready }}</b>
      </button>
      <button
        v-if="own && game.world.events.length" class="item" :class="{ event: game.runningEvents.length }"
        :aria-label="rewards ? `Events, ${rewards} Belohnungen bereit` : 'Events'" @click="game.dialog = { kind: 'events' }"
      >
        <UiIcon name="gift" :size="20" /><span>Events</span><b v-if="rewards">{{ rewards }}</b>
      </button>
      <button
        v-if="own && game.world.rewards.boostersEnabled" class="item" title="Gesammelte Booster ansehen und einlösen"
        :aria-label="stock ? `Booster, ${stock} gesammelt` : 'Booster'" @click="game.dialog = { kind: 'boosters' }"
      >
        <UiIcon name="bolt" :size="20" /><span>Booster</span><b v-if="stock" class="stock">{{ stock }}</b>
      </button>
      <button v-if="own && game.has('medals') && !viewedPlayer" class="item" title="Deine Auszeichnungen und was noch fehlt" @click="game.dialog = { kind: 'medals' }"><UiIcon name="star" :size="20" /><span>Auszeichnungen</span></button>
      <button v-if="game.world.creator" class="item" title="Dein Creator-Code, Registrierungen und Belohnungen" @click="game.dialog = { kind: 'creator' }"><UiIcon name="share" :size="20" /><span>Creator</span></button>
    </NavGroup>
    <button
      v-if="discord" class="item" :title="discord.open ? 'Exklusive Codes und Credits auf unserem Discord' : 'Neuer Wochencode auf Discord'"
      :aria-label="`Discord, ${formatNumber(discordCredits(discord))} Credits warten`" @click="game.dialog = { kind: discord.open ? 'discordAsk' : 'rewards' }"
    >
      <UiIcon name="chat" :size="20" /><span>Discord</span><b v-if="discordCredits(discord)" class="credits">+{{ formatNumber(discordCredits(discord)) }}</b>
    </button>
    <button v-if="game.me?.social && !viewedPlayer" class="item" title="Mit den Wachen eines anderen Accounts spielen" @click="game.dialog = { kind: 'social' }"><UiIcon name="people" :size="20" /><span>Sitzung</span></button>
    <NavGroup v-if="(!game.me?.social || hasContacts) && (all || game.alliance || pending || contacts)" icon="people" label="Gemeinschaft" guide="nav-community" :count="contacts + pending" counted="ungelesen oder offen" :open="group === 'community'" @update:open="toggle('community')($event)">
    <button
        v-if="!game.me?.social" class="item" data-guide="alliance-open"
        :aria-label="pending ? `Verbund, ${pending} ${game.alliance ? 'offene Punkte' : 'Einladungen'}` : 'Verbund'" @click="game.dialog = { kind: 'alliance' }"
      >
        <UiIcon name="people" :size="20" /><span>Verbund</span><b v-if="pending">{{ pending }}</b>
      </button>
      <button v-if="own" class="item" :aria-label="`Postfach, ${game.inboxUnread} ungelesen`" @click="game.dialog = { kind: 'inbox' }"><UiIcon name="mail" :size="20" /><span>Postfach</span><b v-if="game.inboxUnread">{{ game.inboxUnread }}</b></button>
      <button v-if="friends.available" class="item" title="Freunde und Anfragen" @click="game.dialog = { kind: 'friends' }"><UiIcon name="person" :size="20" /><span>Freunde</span><b v-if="friends.incoming">{{ friends.incoming }}</b></button>
      <button v-if="game.has('onlineList') && !viewedPlayer" class="item" title="Wer gerade spielt" @click="game.dialog = { kind: 'statistics', tab: 'online' }"><UiIcon name="radio" :size="20" /><span>Online</span></button>
    </NavGroup>
    <button v-if="game.simple" class="item more" :title="more ? 'Seltenes wieder einklappen' : 'Planung, Wachen und Gemeinschaft'" @click="more = !more"><UiIcon :name="more ? 'up' : 'down'" :size="20" /><span>{{ more ? 'Weniger' : 'Mehr' }}</span></button>
    <i class="space" />
    <NavGroup v-if="hasSites" icon="help" label="Hilfe" guide="help" :count="game.world.unreadTickets || game.newsUnread ? game.world.unreadTickets || 'neu' : 0" counted="" :open="group === 'help'" @update:open="toggle('help')($event)">
      <button
      class="item" :aria-label="game.world.unreadTickets ? `Hilfe, ${game.world.unreadTickets} neue Antworten` : game.newsUnread ? 'Hilfe, Neuigkeiten ungelesen' : 'Hilfe'"
      @click="game.dialog = { kind: 'help', tab: game.world.unreadTickets ? 'tickets' : 'news' }"
    >
      <UiIcon name="help" :size="20" /><span>Hilfe und Neuigkeiten</span><b v-if="game.world.unreadTickets || game.newsUnread">{{ game.world.unreadTickets || 'neu' }}</b>
    </button>
      <a v-if="subsites.wiki" class="item" :href="subsites.wiki" target="_blank" rel="noopener" title="Das Wiki in einem neuen Tab öffnen"><UiIcon name="rules" :size="20" /><span>Wiki</span></a>
      <a v-if="subsites.forum" class="item" :href="subsites.forum" target="_blank" rel="noopener" title="Das Forum in einem neuen Tab öffnen"><UiIcon name="chat" :size="20" /><span>Forum</span></a>
      <a v-if="subsites.news" class="item" :href="subsites.news" target="_blank" rel="noopener" title="Die News-Seite in einem neuen Tab öffnen"><UiIcon name="bell" :size="20" /><span>News</span></a>
      <button v-if="applying" class="item" title="Bewirb dich fürs Team und verfolge deine Bewerbung" @click="game.dialog = { kind: 'application' }"><UiIcon name="shield" :size="20" /><span>Ins Team</span></button>
      <a v-if="subsites.donation" class="item" :href="subsites.donation" target="_blank" rel="noopener" title="Leitstelle-Live freiwillig unterstützen, öffnet einen neuen Tab"><UiIcon name="coins" :size="20" /><span>Spenden</span></a>
    </NavGroup>
    <button v-else
      class="item" data-guide="help" :aria-label="game.world.unreadTickets ? `Hilfe, ${game.world.unreadTickets} neue Antworten` : game.newsUnread ? 'Hilfe, Neuigkeiten ungelesen' : 'Hilfe'"
      @click="game.dialog = { kind: 'help', tab: game.world.unreadTickets ? 'tickets' : 'news' }"
    >
      <UiIcon name="help" :size="20" /><span>Hilfe</span><b v-if="game.world.unreadTickets || game.newsUnread">{{ game.world.unreadTickets || 'neu' }}</b>
    </button>
    <NavGroup icon="sliders" label="Einstellungen" :title="game.me?.name" :open="group === 'settings'" @update:open="toggle('settings')($event)">
      <button class="item" @click="game.dialog = { kind: 'settings' }"><UiIcon name="sliders" :size="20" /><span>Alle Einstellungen</span></button>
      <button class="item wide-only" title="Fenster verschieben, ein- und ausblenden" @click="game.dialog = { kind: 'layout' }"><UiIcon name="windows" :size="20" /><span>Fenster</span></button>
      <button v-if="second.available && !secondRole" class="item no-phone" :title="secondMode === 'lists' ? 'Listen auf dem zweiten Monitor zeigen' : 'Karte auf dem zweiten Monitor zeigen'" @click="second.open"><UiIcon name="windows" :size="20" /><span>Zweites Fenster</span></button>
      <button v-if="own && game.has('streamDeck') && !viewedPlayer" class="item" title="Das Spiel mit den Tasten eines Stream Decks bedienen" @click="game.dialog = { kind: 'settings', tab: 'deck' }"><UiIcon name="deck" :size="20" /><span>Stream Deck</span></button>
      <button v-if="own && game.has('graphicPacks') && !viewedPlayer" class="item" title="Fahrzeuge, Symbole und Banner gestalten" @click="game.dialog = { kind: 'graphics' }"><UiIcon name="palette" :size="20" /><span>Grafikpacks</span></button>
      <button v-if="own && game.has('soundPacks') && !viewedPlayer" class="item" title="Eigene Klingeltöne, Hörner und Hinweistöne" @click="game.dialog = { kind: 'sounds' }"><UiIcon name="sound" :size="20" /><span>Soundpacks</span></button>
      <button v-if="videoOpen || videoChoice" class="item" :title="videoOpen ? 'Video ausblenden' : 'Ein Video als kleines Fenster über dem Spiel zeigen, auch eigene und von YouTube'" @click="videoOpen ? hideVideo() : (game.dialog = { kind: 'videos' })"><UiIcon :name="videoOpen ? 'hide' : 'play'" :size="20" /><span>{{ videoOpen ? 'Video aus' : 'Video' }}</span></button>
      <button v-if="game.has('runGame')" class="item" title="Kleines Laufspiel für die Zeit ohne Einsätze" @click="game.dialog = { kind: 'run' }"><UiIcon name="run" :size="20" /><span>Einsatzlauf</span></button>
      <a v-if="staff" class="item" href="/admin"><UiIcon name="shield" :size="20" /><span>Admin-Bereich</span></a>
      <button class="item" @click="game.logout"><UiIcon name="exit" :size="20" /><span>Abmelden</span></button>
    </NavGroup>
  </nav>
</template>

<style scoped>
.rail { display: flex; flex: none; flex-direction: column; gap: 6px; width: 96px; padding: 12px 6px; }
.rail :deep(.item) { position: relative; display: grid; justify-items: center; gap: 3px; width: 100%; padding: 8px 2px; background: none; border: 0; border-radius: var(--radius); color: var(--text-muted); font-size: 12px; line-height: 1.2; text-align: center; text-decoration: none; transition: background-color var(--quick), color var(--quick); }
.rail :deep(.item:hover), .rail :deep(.item[aria-expanded='true']) { background: var(--surface-2); color: #fff; }
.rail :deep(.item span) { max-width: 100%; overflow: hidden; text-overflow: ellipsis; }
.rail :deep(.item b) { position: absolute; top: 3px; left: calc(50% + 6px); min-width: 17px; padding: 0 4px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 11px; line-height: 17px; }
@media (min-width: 1200px) { .rail .item b.credits { left: auto; right: 6px; } }
.rail :deep(.item .stock) { background: var(--border); }
.rail :deep(.event) { color: #8ce99a; }
.space { flex: 1; }
@media (min-width: 1200px) {
  .rail .shut { display: none; }
  .rail :deep(> .item), .rail :deep(.group > .item) { gap: 5px; padding-block: 11px; }
  /* Der offene Punkt trägt einen roten Strich am Rand, die Leiste braucht dafür keine Pfeile. */
  .rail :deep(.item[aria-expanded='true'])::before { content: ''; position: absolute; inset: 8px auto 8px -6px; width: 3px; background: var(--brand-red); }
  .rail :deep(.panel .item) { display: flex; align-items: center; gap: 12px; padding: 9px 12px; color: var(--text); font-size: 15px; text-align: left; }
  .rail :deep(.panel .item:hover) { background: var(--surface-3); }
  .rail :deep(.panel .item b) { position: static; margin-left: auto; }
}
@media (min-width: 1200px) and (max-height: 840px) {
  .rail { gap: 2px; padding-block: 6px; }
  .rail :deep(> .item), .rail :deep(.group > .item) { gap: 3px; padding-block: 8px; }
}
@media (min-width: 1200px) and (max-height: 700px) { .rail { overflow-y: auto; } }
@media (max-width: 1199px) {
  .rail { display: none; position: fixed; z-index: 2010; top: max(8px, env(safe-area-inset-top)); right: max(10px, env(safe-area-inset-right)); width: min(290px, calc(100vw - 20px)); max-height: calc(100vh - 16px); max-height: calc(100dvh - 16px - env(safe-area-inset-top) - env(safe-area-inset-bottom)); overflow: auto; overscroll-behavior: contain; padding: 0 8px 8px; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius-large); box-shadow: var(--shadow); }
  .rail > .item.shut { position: sticky; z-index: 1; top: 0; width: calc(100% + 16px); margin: 0 -8px; padding-inline: 20px; background: var(--surface-2); border-bottom: 1px solid var(--line); border-radius: 0; }
  .rail.open { display: flex; animation: unfold var(--quick) var(--ease); }
  .rail :deep(.item) { display: flex; flex: none; align-items: center; gap: 12px; min-height: 44px; padding: 8px 12px; color: var(--text); font-size: 15px; text-align: left; }
  .rail :deep(.item b) { position: static; margin-left: auto; }
  .rail :deep(.item b + .turn) { margin-left: 0; }
  .rail :deep(.item > .turn) { margin-left: auto; }
  .wide-only, .space { display: none !important; }
  @media (max-width: 767px) { .no-phone { display: none !important; } }
}
@keyframes unfold { from { opacity: 0; transform: translateY(-6px); } }
</style>
