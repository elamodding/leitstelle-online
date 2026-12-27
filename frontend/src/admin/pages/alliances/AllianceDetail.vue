<script setup lang="ts">
import { onMounted, ref } from 'vue'
import RankEditor from '@/components/RankEditor.vue'
import { formatDate } from '@/lib/format'
import type { RankDraft } from '@/lib/types'
import { adminApi } from '../../api'
import BuildingEditor from '../../components/BuildingEditor.vue'
import { useAdmin } from '../../store'
import type { AllianceDetail } from '../../types'
import AllianceHistory from './AllianceHistory.vue'
import BoardBox from './BoardBox.vue'
import EventBox from './EventBox.vue'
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
  revision.value++
}
onMounted(load)

/** Nach dem Speichern beginnt der Editor neu, denn neue Ränge haben erst jetzt eine Nummer. */
const saved = ref(0)
async function saveRanks(ranks: RankDraft[], known: number[]) {
  if (!await admin.run('Ränge gespeichert.', () => adminApi.saveAllianceRanks(props.id, ranks, known))) return
  await load()
  saved.value++
}
</script>

<template>
  <section class="page">
    <div class="page-head">
      <h1>{{ data ? `${data.name} [${data.tag}]` : 'Verbund' }}</h1>
      <span v-if="data" class="muted">Nr. {{ data.id }}, gegründet am {{ formatDate(data.createdAt) }}</span>
      <button type="button" class="btn" @click="admin.go('verbuende')">Zurück</button>
    </div>
    <p v-if="!data" class="empty">{{ loading ? 'Wird geladen.' : 'Verbund nicht gefunden.' }}</p>
    <template v-else>
      <div class="boxes">
        <ProfileForm :alliance="data" @changed="load" />
        <TreasuryBox :alliance="data" @changed="load" />
      </div>
      <div class="box">
        <h2>Ränge</h2>
        <RankEditor :key="saved" :ranks="data.ranks" :members="data.members" @save="saveRanks" />
      </div>
      <EventBox :alliance="data" @changed="load" />
      <BoardBox :id="data.id" :key="data.id" />
      <MemberList :alliance="data" @changed="load" />
      <div class="box">
        <h2>Verbundsgebäude</h2>
        <BuildingEditor :buildings="data.buildings" :alliance-id="data.id" :editable="admin.can('ALLIANCES')" @changed="load" />
      </div>
      <MergeDissolve :alliance="data" @changed="load" />
      <AllianceHistory v-if="admin.can('AUDIT')" :id="data.id" :revision="revision" />
    </template>
  </section>
</template>
