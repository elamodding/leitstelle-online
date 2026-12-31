<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import RankEditor from '@/components/RankEditor.vue'
import { formatDate, formatNumber, formatRelative } from '@/lib/format'
import type { RankDraft } from '@/lib/types'
import { adminApi } from '../../api'
import BuildingEditor from '../../components/BuildingEditor.vue'
import FactTiles from '../../components/FactTiles.vue'
import PageTitle from '../../components/PageTitle.vue'
import TabBar from '../../components/TabBar.vue'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import { useEntryTab } from '../../tabs'
import type { AllianceDetail } from '../../types'
import { useUnsaved } from '../../unsaved'
import AllianceHistory from './AllianceHistory.vue'
import BoardBox from './BoardBox.vue'
import EventBox from './EventBox.vue'
import FundsBox from './FundsBox.vue'
import MemberList from './MemberList.vue'
import MergeDissolve from './MergeDissolve.vue'
import ProfileForm from './ProfileForm.vue'
import TreasuryBox from './TreasuryBox.vue'

const props = defineProps<{ id: number }>()
const admin = useAdmin()
const data = ref<AllianceDetail>()
const loading = ref(true)
/** Zählt die Ladevorgänge, damit der Verlauf nach jeder Änderung neu geladen wird. */
const revision = ref(0)

async function load() {
  const found = await admin.attempt(() => adminApi.alliance(props.id))
  loading.value = false
  if (!found) return
  data.value = found
  admin.visit('verbuende', props.id, `${found.name} [${found.tag}]`, `Verbund Nr. ${props.id}`)
  revision.value++
}
onMounted(load)

const tabs = computed(() => [
  { key: 'uebersicht', label: 'Übersicht' }, { key: 'profil', label: 'Profil' }, { key: 'kasse', label: 'Kasse' },
  { key: 'mitglieder', label: `Mitglieder (${data.value?.members.length ?? 0})` }, { key: 'raenge', label: 'Ränge' },
  { key: 'gebaeude', label: `Gebäude (${data.value?.buildings.length ?? 0})` }, { key: 'ausgaben', label: 'Projekte und Zuschüsse' }, { key: 'events', label: 'Events' }, { key: 'brett', label: 'Schwarzes Brett' },
  ...(admin.can('ALLIANCES_DELETE') ? [{ key: 'verwaltung', label: 'Zusammenlegen und auflösen' }] : []),
  ...(admin.can('AUDIT') ? [{ key: 'verlauf', label: 'Verlauf' }] : []),
])
const { tab, open } = useEntryTab('verbuende', props.id, () => tabs.value)
const WEEK = 7 * 86_400_000
const tiles = computed(() => {
  const d = data.value
  if (!d) return []
  const seen = d.members.flatMap((m) => (m.lastSeen ? [new Date(m.lastSeen).getTime()] : []))
  const last = Math.max(0, ...seen)
  return [
    { label: 'Kasse', value: formatNumber(d.treasury), note: `${d.taxPercent} % Abgabe`, to: 'kasse' },
    { label: 'Mitglieder', value: formatNumber(d.members.length), note: `${seen.filter((t) => t > Date.now() - WEEK).length} in 7 Tagen aktiv`, to: 'mitglieder' },
    { label: 'Leitung', value: d.members.find((m) => m.rank.kind === 'LEADER')?.name ?? '–', to: 'mitglieder' },
    { label: 'Ränge', value: formatNumber(d.ranks.length), to: 'raenge' },
    { label: 'Gebäude', value: formatNumber(d.buildings.length), to: 'gebaeude' },
    { label: 'Zuletzt jemand da', value: last ? formatRelative(new Date(last).toISOString(), Date.now()) : 'nie' },
    { label: 'Bewerbungen', value: d.applications ? 'offen' : 'geschlossen', to: 'profil' },
  ]
})

const ranksChanged = ref(false)
useUnsaved(() => ranksChanged.value, String(props.id))
/** Nach dem Speichern beginnt der Editor neu, denn neue Ränge haben erst jetzt eine Nummer. */
const saved = ref(0)
async function saveRanks(ranks: RankDraft[], known: number[]) {
  if (!await admin.run('Ränge gespeichert.', () => adminApi.saveAllianceRanks(props.id, ranks, known))) return
  await load()
  ranksChanged.value = false
  saved.value++
}
</script>

<template>
  <section class="page">
    <div class="page-head">
      <PageTitle :title="data ? `${data.name} [${data.tag}]` : 'Verbund'" />
      <span v-if="data" class="muted">Nr. {{ data.id }}, gegründet am {{ formatDate(data.createdAt) }}</span>
    </div>
    <p v-if="!data" class="empty">{{ loading ? 'Wird geladen.' : 'Verbund nicht gefunden.' }}</p>
    <template v-else>
      <TabBar :tabs="tabs" :tab="tab" @open="open" />
      <template v-if="tab === 'uebersicht'">
        <FactTiles :tiles="tiles" @open="open" />
        <div class="boxes">
          <section v-if="data.description" class="box"><h2>Beschreibung</h2><p class="text">{{ data.description }}</p></section>
          <section v-if="data.notice" class="box"><h2>Aushang</h2><p class="text">{{ data.notice }}</p></section>
          <section class="box">
            <h2>Letzte Buchungen der Kasse</h2>
            <ul v-if="data.transactions.length">
              <li v-for="entry in data.transactions.slice(0, 5)" :key="entry.id"><span>{{ entry.reason }}<small class="muted">{{ entry.member ?? '–' }}</small></span><b :class="entry.amount < 0 ? 'amount-out' : 'amount-in'">{{ entry.amount > 0 ? '+' : '' }}{{ formatNumber(entry.amount) }}</b></li>
            </ul>
            <p v-else class="muted">Noch keine.</p>
          </section>
        </div>
      </template>
      <!-- Die Reiter bleiben im Hintergrund bestehen, damit beim Wechseln keine Eingabe verloren geht. -->
      <ProfileForm v-show="tab === 'profil'" :alliance="data" @changed="load" />
      <div v-show="tab === 'raenge'" class="box">
        <h2>Ränge</h2>
        <RightBox right="ALLIANCES_EDIT"><RankEditor :key="saved" :ranks="data.ranks" :members="data.members" @save="saveRanks" @changed="ranksChanged = $event" /></RightBox>
      </div>
      <KeepAlive>
        <TreasuryBox v-if="tab === 'kasse'" :alliance="data" @changed="load" />
        <MemberList v-else-if="tab === 'mitglieder'" :alliance="data" @changed="load" />
        <BuildingEditor v-else-if="tab === 'gebaeude'" :buildings="data.buildings" :alliance-id="data.id" :editable="admin.can('ALLIANCES_EDIT')" @changed="load" />
        <FundsBox v-else-if="tab === 'ausgaben'" :id="data.id" @changed="load" />
        <EventBox v-else-if="tab === 'events'" :alliance="data" @changed="load" />
        <BoardBox v-else-if="tab === 'brett'" :id="data.id" />
        <MergeDissolve v-else-if="tab === 'verwaltung'" :alliance="data" @changed="load" />
        <AllianceHistory v-else-if="tab === 'verlauf'" :id="data.id" :revision="revision" />
      </KeepAlive>
    </template>
  </section>
</template>

<style scoped>
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li { display: flex; justify-content: space-between; gap: 12px; overflow-wrap: anywhere; }
li small { display: block; }
li b { font-weight: 600; white-space: nowrap; }
</style>
