<script setup lang="ts">
import { computed, defineAsyncComponent, onMounted, provide, type Component } from 'vue'
import AuthPage from '@/components/AuthPage.vue'
import MessagePage from '@/components/MessagePage.vue'
import { MISSION_CHOICES } from '@/lib/missionChoices'
import './admin.css'
import FactorPage from './FactorPage.vue'
import { useAdmin, type PageKey } from './store'
import { useWaiting } from './waiting'

const admin = useAdmin()
onMounted(admin.load)
const { open: waiting } = useWaiting()
provide(MISSION_CHOICES, computed(() => admin.missionChoices))

const VIEWS: Record<PageKey, Component> = {
  dashboard: defineAsyncComponent(() => import('./pages/DashboardPage.vue')),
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
  sicherheit: defineAsyncComponent(() => import('./pages/SecurityPage.vue')),
  system: defineAsyncComponent(() => import('./pages/SystemPage.vue')),
  server: defineAsyncComponent(() => import('./pages/ServerPage.vue')),
  audit: defineAsyncComponent(() => import('./pages/AuditPage.vue')),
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
  <div v-else-if="admin.phase === 'ready'" class="admin">
    <aside>
      <p class="wordmark">Leitstelle-<b>Live</b></p>
      <nav aria-label="Verwaltung">
        <a
          v-for="item in admin.pages" :key="item.key" :href="`/admin/${item.key}`"
          :aria-current="admin.page === item.key ? 'page' : undefined" @click.exact.prevent="admin.go(item.key)"
        >{{ item.label }} <b v-if="item.key === 'moderation' && waiting" class="count" :aria-label="`${waiting} offen`">{{ waiting }}</b></a>
      </nav>
      <div class="foot">
        <span class="muted">{{ admin.session?.name }}</span>
        <button class="btn btn-small" @click="admin.leave">Zum Spiel</button>
      </div>
    </aside>
    <main><component :is="VIEWS[admin.page]" v-if="admin.page" :key="admin.page" /></main>
  </div>
  <MessagePage v-else title="Verbindung wird aufgebaut" />
</template>

<style scoped>
.admin { display: grid; grid-template-columns: 190px minmax(0, 1fr); height: 100%; }
aside { display: flex; flex-direction: column; min-height: 0; background: var(--brand-black); border-right: 1px solid var(--line); }
.wordmark { padding: 12px; font: italic 800 19px var(--font-logo); color: #fff; }
.wordmark b { color: var(--brand-red); font-weight: inherit; }
nav { flex: 1; overflow: auto; }
nav a { display: block; padding: 9px 12px; border-left: 3px solid transparent; color: var(--text); text-decoration: none; }
nav a:hover { background: var(--surface-2); }
nav a[aria-current] { border-color: var(--accent); background: var(--surface-3); color: #fff; font-weight: 600; }
.count { float: right; min-width: 21px; margin-left: 6px; padding: 0 6px; border-radius: 11px; background: var(--brand-red); color: #fff; font: 700 13px/21px var(--font-body); text-align: center; }
.foot { display: grid; gap: 6px; padding: 12px; }
main { min-width: 0; min-height: 0; overflow: auto; background: var(--surface-1); }
@media (max-width: 800px) {
  .admin { grid-template: auto minmax(0, 1fr) / minmax(0, 1fr); }
  aside { flex-direction: row; align-items: center; border-right: 0; border-bottom: 1px solid var(--line); }
  .wordmark, .foot .muted { display: none; }
  nav { display: flex; }
  nav a { border-left: 0; border-bottom: 3px solid transparent; white-space: nowrap; }
}
</style>
