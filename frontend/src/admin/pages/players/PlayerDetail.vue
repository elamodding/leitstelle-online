<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../../api'
import BuildingEditor from '../../components/BuildingEditor.vue'
import { formatUntil, isActive } from '../../dates'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'
import HistoryTab from './HistoryTab.vue'
import LoginsTab from './LoginsTab.vue'
import MissionsTab from './MissionsTab.vue'
import OverviewTab from './OverviewTab.vue'
import StaffTab from './StaffTab.vue'
import TransactionsTab from './TransactionsTab.vue'
import MedalsTab from './MedalsTab.vue'
import WarningsTab from './WarningsTab.vue'

const props = defineProps<{ id: number }>()
const admin = useAdmin()
const detail = ref<PlayerDetail>()
const failed = ref(false)
const rank = computed(() => detail.value && rankAt(admin.ranks, detail.value.account.rankPoints))
const tab = ref('overview')
const tabs = computed(() => [
  { key: 'overview', label: 'Übersicht' },
  { key: 'assets', label: 'Gebäude und Fahrzeuge' },
  { key: 'staff', label: 'Personal' },
  { key: 'missions', label: 'Einsätze' },
  { key: 'transactions', label: 'Kontobewegungen' },
  { key: 'logins', label: 'Anmeldungen' },
  { key: 'warnings', label: `Verwarnungen (${detail.value?.warnings.length ?? 0})` },
  ...(admin.can('BOOSTERS') ? [{ key: 'medals', label: 'Auszeichnungen' }] : []),
  ...(admin.can('AUDIT') ? [{ key: 'history', label: 'Verlauf' }] : []),
])
let latest = 0

async function load() {
  const wanted = ++latest
  const result = await admin.attempt(() => adminApi.player(props.id))
  if (wanted !== latest) return
  if (result) detail.value = result
  failed.value = !detail.value
}
onMounted(load)
</script>

<template>
  <section class="page">
    <div class="page-head">
      <button type="button" class="btn" @click="admin.go('spieler')">Zurück zur Liste</button>
      <h1>{{ detail?.account.name ?? `Spieler Nr. ${id}` }}</h1>
      <template v-if="detail">
        <span class="tag">{{ admin.roleName(detail.account.role) }}</span>
        <span v-if="rank" class="tag" :title="`${formatNumber(detail.account.rankPoints)} Rangpunkte`">{{ rank.icon }} {{ rank.name }}</span>
        <span v-if="detail.account.social" class="tag">Social-Media-Account</span>
        <span v-if="detail.account.bannedUntil && isActive(detail.account.bannedUntil)" class="tag tag-bad">Gesperrt: {{ formatUntil(detail.account.bannedUntil) }}</span>
        <a class="btn view" :href="`/?ansicht=${id}`" target="_blank" rel="noopener">Als Spieler ansehen</a>
      </template>
    </div>
    <p v-if="!detail" class="empty">{{ failed ? 'Spieler nicht geladen.' : 'Wird geladen …' }}</p>
    <template v-else>
      <nav class="tabbar" aria-label="Bereiche">
        <button v-for="item in tabs" :key="item.key" type="button" :aria-pressed="tab === item.key" @click="tab = item.key">{{ item.label }}</button>
      </nav>
      <OverviewTab v-if="tab === 'overview'" :detail="detail" @changed="load" />
      <BuildingEditor v-else-if="tab === 'assets'" :buildings="detail.buildings" :vehicles="detail.vehicles" :user-id="id" :editable="admin.can('PLAYERS_EDIT')" @changed="load" />
      <StaffTab v-else-if="tab === 'staff'" :detail="detail" @changed="load" />
      <MissionsTab v-else-if="tab === 'missions'" :missions="detail.missions" @changed="load" />
      <TransactionsTab v-else-if="tab === 'transactions'" :id="id" :initial="detail.transactions" />
      <LoginsTab v-else-if="tab === 'logins'" :logins="detail.logins" :related="detail.related" />
      <MedalsTab v-else-if="tab === 'medals'" :key="detail.account.id" :detail="detail" />
      <WarningsTab v-else-if="tab === 'warnings'" :detail="detail" @changed="load" />
      <HistoryTab v-else-if="tab === 'history'" :id="id" />
    </template>
  </section>
</template>

<style scoped>
.view { text-decoration: none; color: var(--text); }
</style>
