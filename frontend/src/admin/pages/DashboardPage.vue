<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import { formatClock, formatDate, formatNumber } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../api'
import HeatMap from '../charts/HeatMap.vue'
import TimeChart from '../charts/TimeChart.vue'
import FigureTile from '../components/FigureTile.vue'
import PageTitle from '../components/PageTitle.vue'
import { formatStamp } from '../dates'
import type { Figure } from '../insights'
import { useAdmin } from '../store'
import type { AdminOverview, DashboardData, Release } from '../types'

const REFRESH_MS = 10_000
const DAY = 86_400_000
const FIRST_ONLINE = 24

const admin = useAdmin()
const data = ref<DashboardData>()
const overview = ref<AdminOverview>()
const release = ref<Release>()
const days = ref<1 | 7>(1)
const everyone = ref(false)
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  const [numbers, rest] = await Promise.all([admin.attempt(adminApi.dashboard), admin.attempt(adminApi.overview)])
  data.value = numbers ?? data.value
  overview.value = rest ?? overview.value
}
onMounted(async () => {
  timer = setInterval(() => document.hidden || void load(), REFRESH_MS)
  await load()
  // GitHub ist nicht immer erreichbar, dann fehlt der Hinweis eben.
  if (admin.isOwner) release.value = await adminApi.release(false).catch(() => undefined)
})
onBeforeUnmount(() => clearInterval(timer))

const recent = <T extends { at: string }>(list: T[] = [], span: number = days.value) => {
  const since = Date.now() - span * DAY
  return list.filter((item) => Date.parse(item.at) >= since)
}
const online = computed(() => recent(data.value?.samples).map((s) => ({ at: s.at, value: s.online })))
const credits = computed(() => recent(data.value?.samples).map((s) => ({ at: s.at, value: s.creditsTotal })))
const missions = computed(() => recent(data.value?.missionsPerHour).map((h) => ({ at: h.at, value: h.missions })))

/** Verlauf des letzten Tages für die kleinen Linien in den Kacheln, höchstens 48 Punkte. */
function trail(pick: (s: DashboardData['samples'][number]) => number): number[] {
  const list = recent(data.value?.samples, 1).map(pick)
  const step = Math.max(1, Math.floor(list.length / 48))
  return list.filter((_, i) => i % step === 0)
}
const stock = (label: string, value: number, note?: string, unit: Figure['unit'] = 'NUMBER'): Figure => ({ label, value, unit, trend: 'NEUTRAL', note })
const tiles = computed<{ figure: Figure; trail?: number[] }[]>(() => {
  const t = data.value?.tiles
  if (!t) return []
  return [
    { figure: stock('Spieler online', t.online, `von ${formatNumber(t.players)}`), trail: trail((s) => s.online) },
    { figure: stock('Offene Einsätze', t.openMissions, `${t.alarmsPerMinute.toLocaleString('de-DE', { maximumFractionDigits: 1 })} Alarmierungen je Minute`), trail: trail((s) => s.openMissions) },
    { figure: stock('Credits im Umlauf', t.creditsTotal), trail: trail((s) => s.creditsTotal) },
    { figure: stock('Verbünde', t.alliances) },
    { figure: stock('Neue Spieler in 7 Tagen', t.registeredWeek) },
    { figure: stock('Offene Meldungen', t.openReports) },
    { figure: stock('Offene Tickets', t.openTickets) },
  ]
})
const today = computed<Figure[]>(() => (overview.value?.today ?? []).map((t) => ({ label: t.label, value: t.value, before: t.yesterday, unit: 'NUMBER', trend: t.key === 'tickets' ? 'NEUTRAL' : 'GOOD' })))
const players = computed(() => (everyone.value ? overview.value?.online ?? [] : (overview.value?.online ?? []).slice(0, FIRST_ONLINE)))

function when(date: AdminOverview['dates'][number]): string {
  if (Date.parse(date.at) > Date.now()) return `ab ${formatStamp(date.at)}`
  return date.until ? `läuft bis ${formatStamp(date.until)}` : `seit ${formatStamp(date.at)}`
}
const running = (date: AdminOverview['dates'][number]) => Date.parse(date.at) <= Date.now()

const percent = (share: number) => `${Math.round(share * 100)} %`
const gigabytes = (bytes: number) => `${(bytes / 2 ** 30).toLocaleString('de-DE', { maximumFractionDigits: 1 })} GB`
/** Gelb ab drei Vierteln, rot ab neun Zehnteln. */
const meters = computed(() => {
  const s = data.value?.system
  return s ? [
    { label: 'Prozessor', share: Math.max(0, s.cpu), text: percent(Math.max(0, s.cpu)) },
    { label: 'Arbeitsspeicher', share: s.memoryUsed / s.memoryTotal, text: `${gigabytes(s.memoryUsed)} von ${gigabytes(s.memoryTotal)}` },
    { label: 'Speicher des Spiels', share: s.heapUsed / s.heapMax, text: `${gigabytes(s.heapUsed)} von ${gigabytes(s.heapMax)}` },
    { label: 'Datenbankverbindungen', share: s.dbActive / s.dbMax, text: `${s.dbActive} von ${s.dbMax}` },
  ] : []
})
const system = computed(() => {
  const s = data.value?.system
  return s ? [
    ['Version', s.version],
    ['Läuft seit', `${formatDate(s.startedAt)}, ${formatClock(s.startedAt)} Uhr`],
    ['Live-Verbindungen', formatNumber(s.webSockets)],
    ['Überfällige Aufgaben', formatNumber(s.jobsOverdue)],
    ['Antwortzeit Routing', s.routingMs === undefined ? 'keine Antwort' : `${formatNumber(Math.round(s.routingMs))} ms`],
    ['Fehlerrate', s.requests ? `${percent(s.errors / s.requests)} (${formatNumber(s.errors)} von ${formatNumber(s.requests)} Anfragen)` : 'keine Anfragen'],
  ] : []
})
const heat = (share: number) => (share >= 0.9 ? 'full' : share >= 0.75 ? 'warm' : '')
</script>

<template>
  <section class="page">
    <div class="page-head">
      <PageTitle />
      <button v-if="admin.can('STATISTICS')" type="button" class="btn" @click="admin.go('statistik')"><UiIcon name="chart" /> Alle Statistiken</button>
    </div>
    <template v-if="data || overview">
      <p v-if="release?.newer" class="box update">
        <span>Version <strong>{{ release.latest }}</strong> ist fertig. Auf diesem Server läuft {{ release.current }}.</span>
        <button type="button" class="btn btn-primary" @click="admin.go('server', 'update')">Zum Update</button>
      </p>
      <div v-if="overview" class="boxes">
        <section class="box">
          <h2>Zu erledigen</h2>
          <ul v-if="overview.tasks.length" class="todo">
            <li v-for="task in overview.tasks" :key="task.key">
              <button type="button" :class="task.level.toLowerCase()" @click="admin.go(task.page, task.entry)">
                <b v-if="task.badge || task.count > 1">{{ formatNumber(task.count) }}</b>
                <span>{{ task.label }}<small v-if="task.note" class="muted">{{ task.note }}</small></span><UiIcon name="right" />
              </button>
            </li>
          </ul>
          <p v-else class="empty">Alles erledigt.</p>
        </section>
        <section class="box">
          <h2>Läuft und steht an</h2>
          <ul v-if="overview.dates.length" class="dates">
            <li v-for="date in overview.dates" :key="`${date.kind}${date.at}${date.title}`">
              <span><button type="button" class="link" @click="admin.go(date.page)">{{ date.title }}</button><small class="muted">{{ date.note }}</small></span>
              <span class="tag" :class="{ 'tag-good': running(date) }">{{ when(date) }}</span>
            </li>
          </ul>
          <p v-else class="empty">In den nächsten 30 Tagen ist nichts geplant.</p>
        </section>
      </div>

      <div v-if="data" class="tiles"><FigureTile v-for="tile in tiles" :key="tile.figure.label" :figure="tile.figure" :trail="tile.trail" /></div>
      <h2 v-if="today.length">Heute, verglichen mit gestern um diese Zeit</h2>
      <div class="tiles"><FigureTile v-for="figure in today" :key="figure.label" :figure="figure" /></div>

      <div class="actions" role="group" aria-label="Zeitraum der Diagramme">
        <h2>Verlauf</h2>
        <button class="btn btn-small" :aria-pressed="days === 1" @click="days = 1">24 Stunden</button>
        <button class="btn btn-small" :aria-pressed="days === 7" @click="days = 7">7 Tage</button>
      </div>
      <div class="charts">
        <TimeChart title="Spieler online" unit="Spieler" kind="line" zero :data="online" />
        <TimeChart title="Neue Einsätze je Stunde" unit="Einsätze" :kind="days === 1 ? 'bars' : 'line'" zero :data="missions" />
        <TimeChart title="Credits im Umlauf" unit="Credits" kind="line" :data="credits" />
        <div class="box">
          <h2>Systemzustand</h2>
          <div v-for="m in meters" :key="m.label" class="meter" :class="heat(m.share)">
            <span>{{ m.label }}</span><span class="muted">{{ m.text }}</span>
            <span class="track"><span :style="{ width: `${Math.min(100, m.share * 100)}%` }" /></span>
          </div>
          <dl class="facts"><template v-for="[label, value] in system" :key="label"><dt>{{ label }}</dt><dd>{{ value }}</dd></template></dl>
        </div>
      </div>
      <section v-if="overview && admin.can('PLAYERS_VIEW')" class="box">
        <h2>Gerade online ({{ overview.online.length }})</h2>
        <ul v-if="players.length" class="online">
          <li v-for="p in players" :key="p.id"><button type="button" class="link" @click="admin.go('spieler', p.id)">{{ p.name }}</button><small class="muted">{{ [rankAt(admin.ranks, p.rankPoints)?.name, p.alliance].filter(Boolean).join(' · ') }}</small></li>
        </ul>
        <p v-else class="empty">Niemand.</p>
        <button v-if="overview.online.length > FIRST_ONLINE" type="button" class="btn btn-small more" @click="everyone = !everyone">{{ everyone ? 'Weniger zeigen' : 'Alle zeigen' }}</button>
      </section>
      <div v-if="data" class="box">
        <h2>Offene Einsätze in Deutschland</h2>
        <HeatMap :points="data.heat" />
      </div>
    </template>
  </section>
</template>

<style scoped>
.tiles { display: grid; gap: 10px; grid-template-columns: repeat(auto-fit, minmax(min(160px, 47%), 1fr)); }
.charts { display: grid; gap: 14px; grid-template-columns: repeat(auto-fit, minmax(min(460px, 100%), 1fr)); }
.actions h2 { margin-right: 6px; }
.update { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; border-left: 3px solid var(--accent); }
ul { margin: 0; padding: 0; list-style: none; }
li small { display: block; }
.todo { display: grid; gap: 6px; }
.todo button { display: flex; align-items: center; gap: 10px; width: 100%; padding: 8px 10px; background: var(--surface-3); border: 0; border-left: 4px solid var(--border); border-radius: var(--radius); color: var(--text); text-align: left; cursor: pointer; }
.todo button:hover { background: var(--hover); color: #fff; }
.todo b { min-width: 28px; color: #fff; font-size: 18px; text-align: center; }
.todo span { margin-right: auto; }
.todo .warn { border-color: #c98500; }
.todo .urgent { border-color: var(--brand-red); }
.dates { display: grid; gap: 8px; }
.dates li { display: flex; flex-wrap: wrap; align-items: start; justify-content: space-between; gap: 2px 10px; }
.meter { display: grid; grid-template-columns: 1fr auto; gap: 2px 10px; font-size: 14px; }
.track { grid-column: 1 / -1; height: 6px; overflow: hidden; border-radius: 3px; background: var(--surface-3); }
.track span { display: block; height: 100%; background: #b3aea4; }
.warm .track span { background: #c98500; }
.full .track span { background: var(--brand-red); }
.online { display: grid; gap: 6px 14px; grid-template-columns: repeat(auto-fill, minmax(min(190px, 100%), 1fr)); }
.more { justify-self: start; }
</style>
