<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import type { Mission } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MoreButton from '../../components/MoreButton.vue'
import { formatStamp } from '../../dates'
import { fits, usePart } from '../../lists'
import { useAdmin } from '../../store'

const props = defineProps<{ missions: Mission[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const search = ref('')
const found = computed(() => props.missions.filter((m) => fits(search.value, m.keyword, m.address)))
const { part, rest, step, more } = usePart(() => found.value, 50, () => search.value)

async function change(success: string, action: () => Promise<unknown>) {
  if (await admin.run(success, action)) emit('changed')
}
</script>

<template>
  <div class="missions">
    <div class="actions">
      <input v-if="missions.length > 5" v-model="search" class="input find" type="search" placeholder="Stichwort oder Adresse" aria-label="Einsätze suchen" />
      <button v-if="admin.can('LIVE_VIEW')" type="button" class="btn" @click="admin.go('live')">Zum Live-Leitstand</button>
    </div>
    <div v-if="found.length" class="scroll">
      <table class="table">
        <thead>
          <tr>
            <th>Stichwort</th><th>Adresse</th><th>Beginn</th><th class="num">Credits</th><th class="num">Anfahrt</th><th class="num">Vor Ort</th>
            <th v-if="admin.can('LIVE_CONTROL')">Aktionen</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="mission in part" :key="mission.id">
            <td>{{ mission.keyword }}</td>
            <td>{{ mission.address }}</td>
            <td>{{ formatStamp(mission.createdAt) }}</td>
            <td class="num">{{ formatNumber(mission.credits) }}</td>
            <td class="num">{{ mission.vehiclesEnroute }}</td>
            <td class="num">{{ mission.vehiclesOnSite }}</td>
            <td v-if="admin.can('LIVE_CONTROL')">
              <div class="actions">
                <ConfirmButton small title="Mit Belohnung beenden" :text="`„${mission.keyword}“ mit Belohnung beenden?`" @confirm="change('Einsatz beendet', () => adminApi.finishMission(mission.id, true))">Mit Belohnung</ConfirmButton>
                <ConfirmButton small title="Ohne Belohnung beenden" :text="`„${mission.keyword}“ ohne Belohnung beenden?`" @confirm="change('Einsatz beendet', () => adminApi.finishMission(mission.id, false))">Ohne Belohnung</ConfirmButton>
                <ConfirmButton small title="Einsatz löschen" :text="`„${mission.keyword}“ löschen?`" @confirm="change('Einsatz gelöscht', () => adminApi.deleteMission(mission.id))">Löschen</ConfirmButton>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">{{ search ? 'Kein Einsatz passt zur Suche.' : 'Keine offenen Einsätze.' }}</p>
    <MoreButton :rest="rest" :step="step" @more="more" />
  </div>
</template>

<style scoped>
.find { flex: 0 1 260px; }
.missions { display: grid; gap: 12px; }
</style>
