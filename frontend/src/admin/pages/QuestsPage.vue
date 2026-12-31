<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { METRIC_NAME } from '@/lib/quests'
import type { QuestMetric } from '@/lib/types'
import { adminApi } from '../api'
import SaveBar from '../components/SaveBar.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import RightBox from '../components/RightBox.vue'
import { trackProblem } from '../quests'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { QuestAdminOverview, QuestPlan } from '../types'
import { useUnsaved } from '../unsaved'
import TrackFields from './quests/TrackFields.vue'

const admin = useAdmin()
const MAX_QUESTS = 200
const TRACKS = [
  { key: 'daily', tab: 'taeglich', period: 'DAY' },
  { key: 'weekly', tab: 'woechentlich', period: 'WEEK' },
  { key: 'monthly', tab: 'monatlich', period: 'MONTH' },
] as const
const data = ref<QuestAdminOverview>()
const plan = ref<QuestPlan>()
const busy = ref(false)
const unsaved = computed(() => !!plan.value && JSON.stringify(plan.value) !== JSON.stringify(data.value?.plan))
useUnsaved(() => unsaved.value, '')
const { tabs, tab, open } = useTab('missionen')
const t = computed(() => TRACKS.find((track) => track.tab === tab.value)!)
const counts = computed(() => plan.value && Object.fromEntries(TRACKS.map((track) => [track.tab, plan.value![track.key].quests.length])))

function show(result: QuestAdminOverview | undefined) {
  if (!result) return
  data.value = result
  plan.value = JSON.parse(JSON.stringify(result.plan))
}
onMounted(async () => show(await admin.attempt(adminApi.quests)))

async function send(text: string, action: () => Promise<QuestAdminOverview>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  show(result)
  admin.notify(text)
}
const metrics = (Object.keys(METRIC_NAME) as QuestMetric[]).filter((m) => m !== 'CATCH')
const stat = (period: string) => data.value?.stats.find((s) => s.period === period)
/** Der erste Fehler, auch aus einem verdeckten Reiter. */
const problem = computed(() => {
  for (const track of plan.value ? TRACKS : []) {
    const text = trackProblem(plan.value![track.key])
    if (text) return `${tabs.find((entry) => entry.key === track.tab)!.label}: ${text}`
  }
  return undefined
})
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <p v-if="data && !data.enabled" role="alert">Missionen sind zurzeit abgeschaltet. Einschalten kannst du sie unter „System“ bei den Funktionen.</p>
    <HelpNote>Aus diesen Listen bekommt jeder Spieler seine eigene Auswahl: neue um Mitternacht, montags und am Monatsersten. Was jemand nicht schaffen kann, wird nicht ausgewählt, zum Beispiel Rettungsdienst ohne eigenes Rettungsfahrzeug. Änderungen gelten ab dem nächsten Zeitraum, laufende Missionen bleiben, wie sie sind.</HelpNote>
    <TabBar :tabs="tabs" :tab="tab" :counts="counts" soft @open="open($event as typeof tab)" />
    <form v-if="plan" @submit.prevent="send('Missionen gespeichert', () => adminApi.saveQuests(plan!))">
      <RightBox right="BOOSTERS_EDIT">
      <section :key="t.key" class="box">
        <p v-if="stat(t.period)" class="muted">Zurzeit: {{ formatNumber(stat(t.period)!.players) }} Spieler, {{ formatNumber(stat(t.period)!.done) }} von {{ formatNumber(stat(t.period)!.quests) }} Missionen geschafft, {{ formatNumber(stat(t.period)!.claimed) }} abgeholt</p>
        <TrackFields v-model="plan[t.key]" :metrics="metrics" :max="MAX_QUESTS" :min="1" />
      </section>
      <SaveBar :changed="unsaved" :busy="busy" :problem="problem" @discard="show(data)">
        <ConfirmButton title="Zurücksetzen" text="Alle Missionen, Anzahlen und Belohnungen des Spiels wiederherstellen?" :disabled="busy" @confirm="send('Missionen zurückgesetzt', adminApi.resetQuests)">Auf Vorgabe zurücksetzen</ConfirmButton>
      </SaveBar>
      </RightBox>
    </form>
  </section>
</template>

<style scoped>
form { display: grid; gap: 14px; }
</style>
