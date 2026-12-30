<script setup lang="ts">
import { computed, defineAsyncComponent, onMounted, provide, ref, type Component } from 'vue'
import AuthPage from '@/components/AuthPage.vue'
import MessagePage from '@/components/MessagePage.vue'
import UiIcon from '@/components/UiIcon.vue'
import { MISSION_CHOICES } from '@/lib/missionChoices'
import './admin.css'
import DevicesDialog from './components/DevicesDialog.vue'
import AdminNav from './components/AdminNav.vue'
import GlobalSearch from './components/GlobalSearch.vue'
import FactorPage from './FactorPage.vue'
import { PAGES } from './pages'
import { useAdmin, type PageKey } from './store'
import { useWaiting } from './waiting'

const admin = useAdmin()
onMounted(admin.load)
const { tasks, open } = useWaiting()
/** Ausgeklapptes Menü auf schmalen Bildschirmen. */
const menu = ref(false)
const devices = ref(false)
const here = computed(() => PAGES.find((p) => p.key === admin.page)?.label)
provide(MISSION_CHOICES, computed(() => admin.missionChoices))

const VIEWS: Record<PageKey, Component> = {
  dashboard: defineAsyncComponent(() => import('./pages/DashboardPage.vue')),
  statistik: defineAsyncComponent(() => import('./pages/StatisticsPage.vue')),
  live: defineAsyncComponent(() => import('./pages/LivePage.vue')),
  spieler: defineAsyncComponent(() => import('./pages/PlayersPage.vue')),
  verbuende: defineAsyncComponent(() => import('./pages/AlliancesPage.vue')),
  massenaktionen: defineAsyncComponent(() => import('./pages/BulkPage.vue')),
  inhalte: defineAsyncComponent(() => import('./pages/ContentPage.vue')),
  texte: defineAsyncComponent(() => import('./pages/TextsPage.vue')),
  wirtschaft: defineAsyncComponent(() => import('./pages/EconomyPage.vue')),
  raenge: defineAsyncComponent(() => import('./pages/RanksPage.vue')),
  booster: defineAsyncComponent(() => import('./pages/BoostersPage.vue')),
  auszeichnungen: defineAsyncComponent(() => import('./pages/MedalsPage.vue')),
  missionen: defineAsyncComponent(() => import('./pages/QuestsPage.vue')),
  feiertage: defineAsyncComponent(() => import('./pages/HolidaysPage.vue')),
  meilensteine: defineAsyncComponent(() => import('./pages/MilestonesPage.vue')),
  creator: defineAsyncComponent(() => import('./pages/CreatorsPage.vue')),
  schulen: defineAsyncComponent(() => import('./pages/SchoolsPage.vue')),
  events: defineAsyncComponent(() => import('./pages/EventsPage.vue')),
  moderation: defineAsyncComponent(() => import('./pages/ModerationPage.vue')),
  kommunikation: defineAsyncComponent(() => import('./pages/CommunicationPage.vue')),
  tickets: defineAsyncComponent(() => import('./pages/TicketsPage.vue')),
  bewerbungen: defineAsyncComponent(() => import('./pages/ApplicationsPage.vue')),
  sicherheit: defineAsyncComponent(() => import('./pages/SecurityPage.vue')),
  system: defineAsyncComponent(() => import('./pages/SystemPage.vue')),
  server: defineAsyncComponent(() => import('./pages/ServerPage.vue')),
  audit: defineAsyncComponent(() => import('./pages/AuditPage.vue')),
  spenden: defineAsyncComponent(() => import('./pages/DonationPage.vue')),
  rechtliches: defineAsyncComponent(() => import('./pages/LegalPage.vue')),
  team: defineAsyncComponent(() => import('./pages/TeamPage.vue')),
}
</script>

<template>
  <AuthPage v-if="admin.phase === 'login'" @done="admin.load" />
  <FactorPage v-else-if="admin.phase === 'factor'" />
  <MessagePage v-else-if="admin.phase === 'denied'" title="Kein Zugang">
    Dieser Bereich ist dem Team vorbehalten. <a href="/">Zum Spiel</a>
  </MessagePage>
  <MessagePage v-else-if="admin.phase === 'offline'" title="Keine Verbindung">
    Der Server ist gerade nicht erreichbar. Lade die Seite gleich noch einmal.
  </MessagePage>
  <div v-else-if="admin.phase === 'ready'" class="admin" :class="{ unfolded: menu }" @keydown.esc="menu = false">
    <aside>
      <div class="top">
        <button type="button" class="btn burger" :aria-expanded="menu" :aria-label="menu ? 'Menü schließen' : 'Menü öffnen'" @click="menu = !menu">
          <UiIcon :name="menu ? 'close' : 'grip'" :size="18" /><b v-if="open && !menu" class="count">{{ open }}</b>
        </button>
        <p class="wordmark">Leitstelle-<b>Live</b></p>
        <strong class="here">{{ here }}</strong>
        <GlobalSearch />
      </div>
      <div class="fold">
        <AdminNav :tasks="tasks" @opened="menu = false" />
        <div class="foot">
          <span class="muted">{{ admin.session?.name }}<br />{{ admin.session ? admin.roleName(admin.session.role) : '' }}</span>
          <button class="btn btn-small" title="Gemerkte Geräte" aria-label="Gemerkte Geräte" @click="devices = true"><UiIcon name="shield" :size="15" /></button>
          <button class="btn btn-small" @click="admin.leave">Zum Spiel</button>
        </div>
      </div>
    </aside>
    <main @click="menu = false"><component :is="VIEWS[admin.page]" v-if="admin.page" :key="admin.page" /></main>
    <Teleport to="body"><DevicesDialog v-if="devices" @close="devices = false" /></Teleport>
  </div>
  <MessagePage v-else title="Verbindung wird aufgebaut" />
</template>

<style scoped>
.admin { display: grid; grid-template-columns: 222px minmax(0, 1fr); height: 100%; }
aside { display: flex; flex-direction: column; min-height: 0; background: var(--brand-black); border-right: 1px solid var(--line); }
.top { display: grid; }
.fold { flex: 1; display: flex; flex-direction: column; min-height: 0; }
.wordmark { padding: 12px 12px 10px; font: italic 800 19px var(--font-logo); color: #fff; }
.wordmark b { color: var(--brand-red); font-weight: inherit; }
.burger, .here { display: none; }
.foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 10px 12px; border-top: 1px solid var(--line); font-size: 13px; }
.foot .btn { flex: none; }
.foot > span { flex: 1; min-width: 0; }
main { min-width: 0; min-height: 0; overflow: auto; background: var(--surface-1); }
@media (max-width: 800px) {
  .admin { position: relative; grid-template: auto minmax(0, 1fr) / minmax(0, 1fr); }
  aside { border-right: 0; border-bottom: 1px solid var(--line); }
  .top { display: flex; align-items: center; gap: 10px; padding: 7px 10px; }
  .wordmark { display: none; }
  .burger { display: inline-flex; align-items: center; padding: 8px 10px; }
  .here { display: block; margin-right: auto; color: #fff; }
  .fold { display: none; }
  .unfolded aside { position: absolute; inset: 0; z-index: 1000; }
  .unfolded .fold { display: flex; }
}
</style>
