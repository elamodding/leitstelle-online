<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../../api'
import BuildingEditor from '../../components/BuildingEditor.vue'
import PageTitle from '../../components/PageTitle.vue'
import TabBar from '../../components/TabBar.vue'
import { formatUntil, isActive } from '../../dates'
import { useAdmin } from '../../store'
import { useEntryTab } from '../../tabs'
import type { PlayerDetail } from '../../types'
import AccountTab from './AccountTab.vue'
import DevicesTab from './DevicesTab.vue'
import HistoryTab from './HistoryTab.vue'
import LoginsTab from './LoginsTab.vue'
import MedalsTab from './MedalsTab.vue'
import MissionsTab from './MissionsTab.vue'
import ModerationTab from './ModerationTab.vue'
import OverviewTab from './OverviewTab.vue'
import StaffTab from './StaffTab.vue'
import TicketsTab from './TicketsTab.vue'
import TransactionsTab from './TransactionsTab.vue'

const props = defineProps<{ id: number }>()
const admin = useAdmin()
const detail = ref<PlayerDetail>()
const failed = ref(false)
/** Zählt die Ladevorgänge, damit Reiter mit eigenen Daten mit „Aktualisieren“ neu laden. */
const revision = ref(0)
const rank = computed(() => detail.value && rankAt(admin.ranks, detail.value.account.rankPoints))
const some = (list?: unknown[]) => (list?.length ? ` (${formatNumber(list.length)})` : '')
const tabs = computed(() => [
  { key: 'uebersicht', label: 'Übersicht' },
  ...(admin.isOwner || admin.can('PLAYERS_MONEY') || admin.can('PLAYERS_RANK') || admin.can('PLAYERS_LOGIN') || admin.can('PLAYERS_DELETE') ? [{ key: 'konto', label: 'Konto' }] : []),
  { key: 'moderation', label: `Moderation${some(detail.value?.warnings)}` },
  { key: 'gebaeude', label: 'Gebäude und Fahrzeuge' },
  { key: 'personal', label: 'Personal' },
  { key: 'einsaetze', label: `Einsätze${some(detail.value?.missions)}` },
  { key: 'bewegungen', label: 'Kontobewegungen' },
  ...(admin.can('TICKETS') ? [{ key: 'tickets', label: 'Tickets' }] : []),
  { key: 'anmeldungen', label: 'Anmeldungen' },
  { key: 'geraete', label: 'Technische Daten' },
  ...(admin.can('BOOSTERS') ? [{ key: 'auszeichnungen', label: 'Auszeichnungen' }] : []),
  ...(admin.can('AUDIT') ? [{ key: 'verlauf', label: 'Verlauf' }] : []),
])
const { tab, open } = useEntryTab('spieler', props.id, () => tabs.value)
let latest = 0

async function load() {
  const wanted = ++latest
  const result = await admin.attempt(() => adminApi.player(props.id))
  if (wanted !== latest) return
  if (result) {
    detail.value = result
    revision.value++
    admin.visit('spieler', props.id, result.account.name, `Spieler Nr. ${props.id}`)
  }
  failed.value = !detail.value
}
onMounted(load)
</script>

<template>
  <section class="page">
    <div class="page-head">
      <PageTitle :title="detail?.account.name ?? `Spieler Nr. ${id}`" :online="detail?.online" />
      <template v-if="detail">
        <span class="tag">{{ admin.roleName(detail.account.role) }}</span>
        <span v-if="rank" class="tag" :title="`${formatNumber(detail.account.rankPoints)} Rangpunkte`">{{ rank.icon }} {{ rank.name }}</span>
        <span v-if="detail.account.social" class="tag">Social-Media-Account</span>
        <span v-if="detail.account.bannedUntil && isActive(detail.account.bannedUntil)" class="tag tag-bad">Gesperrt: {{ formatUntil(detail.account.bannedUntil) }}</span>
        <span v-if="isActive(detail.account.mutedUntil)" class="tag tag-bad">Stumm: {{ formatUntil(detail.account.mutedUntil!) }}</span>
        <button type="button" class="btn" @click="load">Aktualisieren</button>
        <a class="btn view" :href="`/?ansicht=${id}`" target="_blank" rel="noopener">Als Spieler ansehen</a>
      </template>
    </div>
    <p v-if="!detail" class="empty">{{ failed ? 'Spieler nicht geladen.' : 'Wird geladen …' }}</p>
    <template v-else>
      <TabBar :tabs="tabs" :tab="tab" @open="open" />
      <OverviewTab v-if="tab === 'uebersicht'" :detail="detail" :tabs="tabs.map((t) => t.key)" @changed="load" @open="open" />
      <AccountTab v-else-if="tab === 'konto'" :detail="detail" @changed="load" />
      <ModerationTab v-else-if="tab === 'moderation'" :detail="detail" @changed="load" />
      <BuildingEditor v-else-if="tab === 'gebaeude'" :buildings="detail.buildings" :vehicles="detail.vehicles" :user-id="id" :editable="admin.can('PLAYERS_EDIT')" :show-vehicles="admin.id?.endsWith('/fahrzeuge')" @changed="load" />
      <StaffTab v-else-if="tab === 'personal'" :detail="detail" @changed="load" />
      <MissionsTab v-else-if="tab === 'einsaetze'" :missions="detail.missions" @changed="load" />
      <TransactionsTab v-else-if="tab === 'bewegungen'" :id="id" :revision="revision" />
      <TicketsTab v-else-if="tab === 'tickets'" :id="id" :revision="revision" />
      <LoginsTab v-else-if="tab === 'anmeldungen'" :logins="detail.logins" :related="detail.related" />
      <DevicesTab v-else-if="tab === 'geraete'" :id="id" :revision="revision" />
      <MedalsTab v-else-if="tab === 'auszeichnungen'" :key="detail.account.id" :detail="detail" />
      <HistoryTab v-else-if="tab === 'verlauf'" :id="id" :revision="revision" />
    </template>
  </section>
</template>

<style scoped>
.view { text-decoration: none; color: var(--text); }
</style>
