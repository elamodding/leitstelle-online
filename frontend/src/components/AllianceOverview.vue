<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame, type AllianceTab } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { api } from '@/lib/api'
import { formatDate, formatNumber, formatRelative } from '@/lib/format'
import { isMajor, PHASE_LABEL, phaseOf } from '@/lib/mission'
import type { AllianceNews, AllianceOverviewData } from '@/lib/types'
import AllianceHeader from './AllianceHeader.vue'
import AllianceRank from './AllianceRank.vue'
import BarChart from './BarChart.vue'
import OrgIcon from './OrgIcon.vue'
import RankMark from './RankMark.vue'
import UiIcon from './UiIcon.vue'

/** Startseite des eigenen Verbunds. Lädt die Zahlen neu, solange sie offen ist. */
const emit = defineEmits<{ open: [tab: AllianceTab] }>()
const REFRESH = 30_000
const SHOWN = 6
const game = useGame()
const { busy, update } = useAllianceAction()
const alliance = computed(() => game.alliance)
const data = ref<AllianceOverviewData>()
const failed = ref(false)
let timer: ReturnType<typeof setInterval> | undefined

async function load(quiet = false) {
  if (quiet && document.hidden) return
  try {
    data.value = await api.allianceOverview()
    failed.value = false
  } catch {
    failed.value = true
  }
}
/** Eigener Bereich auf dem Discord-Server, leer ohne. */
const discord = ref('')
onMounted(() => {
  void load()
  void api.discord().then((d) => (discord.value = d.alliance), () => undefined)
  timer = setInterval(() => void load(true), REFRESH)
})
onBeforeUnmount(() => clearInterval(timer))

const online = computed(() => alliance.value?.members.filter((m) => data.value?.online.includes(m.id) || game.isMine({ userId: m.id })) ?? [])
const applications = computed(() => alliance.value?.requests.filter((r) => r.kind === 'APPLICATION').length ?? 0)
/** Freigegebene Einsätze und Großlagen, die gerade laufen, Großlagen zuerst. */
const running = computed(() => [...game.missions.values()].filter((m) => m.allianceId && !m.global).sort((a, b) => Number(isMajor(b)) - Number(isMajor(a)) || b.id - a.id))
const everything = ref(false)
const shown = computed(() => (everything.value ? running.value : running.value.slice(0, SHOWN)))

const tiles = computed(() => {
  const d = data.value
  const a = alliance.value
  if (!d || !a) return []
  return [
    { label: `Platz von ${formatNumber(d.alliances)} Verbünden`, value: `${d.place}.`, hint: `${formatNumber(d.points)} Rangpunkte aller Mitglieder zusammen` },
    { label: 'Credits in der Kasse', value: formatNumber(a.treasury), hint: `Abgabe ${a.taxPercent} %` },
    { label: 'Gemeinsame Einsätze', value: formatNumber(d.missions), hint: 'Freigegeben und beendet' },
    { label: 'Großlagen geschafft', value: formatNumber(d.majors) },
    { label: 'Wachen der Mitglieder', value: formatNumber(d.stations) },
    { label: 'Fahrzeuge der Mitglieder', value: formatNumber(d.vehicles) },
  ]
})

const short = new Intl.DateTimeFormat('de-DE', { day: 'numeric', month: 'numeric', timeZone: 'UTC' })
const long = new Intl.DateTimeFormat('de-DE', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const bars = computed(() => data.value?.days.map((d) => ({ label: short.format(new Date(d.day)), name: long.format(new Date(d.day)), value: d.missions })) ?? [])

function newsText(n: AllianceNews): string {
  const name = n.name ?? 'Jemand'
  if (n.kind === 'JOINED') return `${name} ist dem Verbund beigetreten`
  if (n.kind === 'MAJOR') return `Großlage „${n.text}“ geschafft, gestartet von ${name}`
  const amount = `${formatNumber(Math.abs(n.amount ?? 0))} Credits`
  if (n.text === 'Spende') return `${name} hat ${amount} gespendet`
  return `${n.text}: ${amount} ${(n.amount ?? 0) < 0 ? 'aus der Kasse' : 'in die Kasse'}${n.name ? ` (${n.name})` : ''}`
}
const NEWS_ICON = { JOINED: 'people', MAJOR: 'missions', BOOKING: 'coins' } as const

const notice = ref<string>()
async function saveNotice() {
  const text = notice.value?.trim() ?? ''
  if (await update(() => api.saveNotice(text))) notice.value = undefined
}
</script>

<template>
  <div v-if="alliance" class="pane">
    <AllianceHeader large :item="alliance">
      <div class="self"><span>Dein Rang</span><AllianceRank :rank="alliance.rank" /></div>
      <a v-if="discord" class="btn" :href="discord" target="_blank" rel="noopener noreferrer">Verbund auf Discord</a>
    </AllianceHeader>

    <button v-if="applications" class="card row waiting" @click="emit('open', 'requests')">
      <UiIcon name="mail" :size="18" /><strong>{{ applications === 1 ? 'Eine Bewerbung wartet' : `${applications} Bewerbungen warten` }} auf eine Antwort</strong><span class="push">Ansehen</span>
    </button>

    <dl v-if="tiles.length" class="tiles"><div v-for="t in tiles" :key="t.label"><dt>{{ t.label }}</dt><dd>{{ t.value }}</dd><small v-if="t.hint" class="muted">{{ t.hint }}</small></div></dl>
    <p v-if="failed" class="muted" role="status">{{ data ? 'Die Zahlen ließen sich gerade nicht erneuern.' : 'Die Zahlen sind gerade nicht erreichbar.' }} <button class="btn btn-small" @click="load()">Erneut versuchen</button></p>

    <div class="columns">
      <div class="column">
        <section class="box">
          <header><h3>Mitteilung der Leitung</h3><button v-if="game.can('NOTICE') && notice === undefined" class="btn btn-small" @click="notice = alliance.notice">Bearbeiten</button></header>
          <form v-if="notice !== undefined && game.can('NOTICE')" class="edit" @submit.prevent="saveNotice">
            <textarea v-model="notice" class="input" rows="4" maxlength="500" aria-label="Mitteilung der Leitung" />
            <div class="row">
              <button class="btn btn-small btn-primary" :disabled="busy">Mitteilung speichern</button>
              <button type="button" class="btn btn-small" @click="notice = undefined">Abbrechen</button>
            </div>
          </form>
          <p v-else-if="alliance.notice" class="multiline">{{ alliance.notice }}</p>
          <p v-else class="muted">Gerade gibt es keine Mitteilung.</p>
        </section>

        <section class="box">
          <header><h3>Laufende Einsätze <span class="muted">{{ running.length || '' }}</span></h3><button v-if="game.can('MAJOR')" class="btn btn-small" @click="emit('open', 'majors')">Großlage starten</button></header>
          <ul v-if="running.length" class="list">
            <li v-for="m in shown" :key="m.id">
              <button class="mission" :class="{ major: isMajor(m) }" @click="game.dialog = { kind: 'mission', id: m.id }">
                <OrgIcon :org="m.org" :size="20" />
                <span class="what"><strong>{{ m.keyword }}</strong><small class="muted">{{ isMajor(m) ? `Großlage, gestartet von ${m.ownerName}` : m.major ? 'Verbandsevent' : `freigegeben von ${m.ownerName}` }}{{ m.address ? `, ${m.address}` : '' }}</small></span>
                <span class="state">{{ PHASE_LABEL[phaseOf(m)] }}</span>
              </button>
            </li>
          </ul>
          <p v-else class="muted">Kein gemeinsamer Einsatz läuft. Gib im Einsatzfenster einen eigenen Einsatz frei, dann können alle mithelfen.</p>
          <button v-if="running.length > SHOWN" class="btn btn-small" @click="everything = !everything">{{ everything ? 'Weniger zeigen' : `Alle ${running.length} zeigen` }}</button>
        </section>

        <section v-if="data" class="box"><BarChart title="Gemeinsame Einsätze, letzte 14 Tage" unit="beendet" :bars="bars" /></section>

        <section class="box">
          <header><h3>Über den Verbund</h3><button v-if="game.can('PROFILE')" class="btn btn-small" @click="emit('open', 'profile')">Verbund gestalten</button></header>
          <p v-if="alliance.description" class="multiline">{{ alliance.description }}</p>
          <p class="muted">Gegründet am {{ formatDate(alliance.createdAt) }}</p>
        </section>
      </div>

      <div class="column">
        <section class="box">
          <header><h3>Online <span class="muted">{{ online.length }} von {{ alliance.members.length }}</span></h3><button class="btn btn-small" @click="emit('open', 'members')">Alle Mitglieder</button></header>
          <ul class="list people">
            <li v-for="m in online" :key="m.id"><i aria-hidden="true" /><strong>{{ m.name }}</strong><AllianceRank :rank="m.rank" /><RankMark :points="m.rankPoints" :staff="m.staff" /></li>
          </ul>
        </section>

        <section v-if="data" class="box">
          <header><h3>Am meisten geholfen</h3><button class="btn btn-small" @click="emit('open', 'treasury')">Kasse</button></header>
          <ol v-if="data.contributors.length" class="list top">
            <li v-for="(c, i) in data.contributors" :key="c.userId"><b>{{ i + 1 }}</b><strong>{{ c.name }}</strong><span class="muted">{{ formatNumber(c.paid) }} Credits, {{ c.missions === 1 ? '1 Einsatz' : `${formatNumber(c.missions)} Einsätze` }}</span></li>
          </ol>
          <p v-else class="muted">In den letzten 30 Tagen hat noch niemand gespendet oder einen Einsatz freigegeben.</p>
          <small v-if="data.contributors.length" class="muted">Letzte 30 Tage: Abgaben und Spenden, freigegebene Einsätze</small>
        </section>

        <section v-if="data" class="box">
          <header><h3>Neuigkeiten</h3></header>
          <ul class="list news">
            <li v-for="(n, i) in data.news" :key="i"><UiIcon :name="NEWS_ICON[n.kind]" :size="17" /><span>{{ newsText(n) }}<small class="muted">{{ formatRelative(n.at, game.now) }}</small></span></li>
          </ul>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.self { display: grid; justify-items: end; gap: 2px; color: #fff; font-weight: 600; }
.self > span:first-child { color: #dee2e6; font-size: 12px; font-weight: 400; }
.waiting { width: 100%; border-color: var(--brand-red); text-align: left; }
.push { margin-left: auto; text-decoration: underline; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; margin: 0; }
.tiles div { display: grid; align-content: start; gap: 2px; padding: 12px 14px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
dt { order: 1; color: var(--text-muted); font-size: 13px; }
dd { margin: 0; color: #fff; font: 700 26px/1.1 var(--font-head); font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.tiles small { order: 2; font-size: 12px; }
.columns { display: grid; grid-template-columns: minmax(0, 3fr) minmax(0, 2fr); gap: 14px; align-items: start; }
.column { display: grid; gap: 14px; min-width: 0; }
@media (max-width: 1050px) { .columns { grid-template-columns: minmax(0, 1fr); } }
.box { display: grid; gap: 10px; min-width: 0; padding: 14px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.box > header { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
h3 .muted { font: 400 14px var(--font-body); }
.box > .btn { justify-self: start; }
.edit { display: grid; gap: 8px; }
.list { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
.list strong { color: #fff; overflow-wrap: anywhere; }
.mission { display: flex; align-items: center; gap: 10px; width: 100%; padding: 9px 10px; background: var(--surface-3); border: 1px solid var(--line); border-left: 3px solid var(--border); border-radius: var(--radius); text-align: left; }
.mission:hover { border-color: var(--text-muted); }
.mission.major { border-left-color: var(--brand-red); }
.what { display: grid; flex: 1; min-width: 0; overflow-wrap: anywhere; }
.state { font-size: 13px; text-align: right; }
.people li, .top li { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 9px; }
.people i { width: 8px; height: 8px; border-radius: 50%; background: #58b368; }
.top b { min-width: 18px; color: var(--text-muted); font-variant-numeric: tabular-nums; }
.top .muted { margin-left: auto; font-size: 13px; }
.news li { display: grid; grid-template-columns: 20px minmax(0, 1fr); gap: 9px; }
.news .ui-icon { margin-top: 3px; color: var(--text-muted); }
.news small { display: block; }
</style>
