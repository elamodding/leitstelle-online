<script setup lang="ts">
import { onMounted, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { AD_STATE } from '@/lib/alliance'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { AllianceAd } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'

/** Werbung der Verbünde auf Discord, laufende zuerst. */
const admin = useAdmin()
const ads = ref<AllianceAd[]>()
const stopping = ref<AllianceAd>()
const reason = ref('')
const refund = ref(true)

async function load() {
  ads.value = await admin.attempt(() => adminApi.allianceAds()) ?? ads.value
}
onMounted(load)

function ask(ad: AllianceAd) {
  stopping.value = ad
  reason.value = ''
  refund.value = true
}
async function stop() {
  const ad = stopping.value
  if (!ad || !await admin.run('Werbung beendet.', () => adminApi.stopAd(ad.id, refund.value, reason.value))) return
  stopping.value = undefined
  await load()
}
const rest = (ad: AllianceAd) => Math.floor(ad.price * (ad.total - ad.sent) / ad.total)
</script>

<template>
  <section>
    <h2>Werbung auf Discord</h2>
    <p v-if="ads && !ads.length" class="empty">Noch keine Werbung gebucht.</p>
    <div v-else class="scroll">
      <table class="table">
        <thead><tr><th>Verbund</th><th>Text</th><th>Gebucht</th><th class="num">Gesendet</th><th class="num">Preis</th><th>Stand</th><th></th></tr></thead>
        <tbody>
          <tr v-for="ad in ads" :key="ad.id">
            <td><button type="button" class="link" @click="admin.go('verbuende', ad.allianceId)">{{ ad.alliance }}</button></td>
            <td class="text">{{ ad.text }}</td>
            <td>{{ formatDateTime(ad.createdAt) }}, {{ ad.author ?? 'gelöschtes Konto' }}</td>
            <td class="num">{{ ad.sent }} / {{ ad.total }}</td>
            <td class="num">{{ formatNumber(ad.price) }}</td>
            <td>{{ AD_STATE[ad.state] }}</td>
            <td><button v-if="ad.state === 'RUNNING' && admin.can('ALLIANCES_EDIT')" type="button" class="btn btn-small" @click="ask(ad)">Beenden</button></td>
          </tr>
        </tbody>
      </table>
    </div>
    <BaseDialog v-if="stopping" title="Werbung beenden" @close="stopping = undefined">
      <form class="form" @submit.prevent="stop">
        <p>Bereits gesendete Nachrichten bleiben auf Discord stehen, dort löscht sie ein Moderator.</p>
        <label class="field">Begründung <input v-model="reason" class="input" maxlength="200" required /></label>
        <label class="check"><input v-model="refund" type="checkbox" /> Rest von {{ formatNumber(rest(stopping)) }} Credits in die Verbundskasse zurückbuchen</label>
        <div class="actions">
          <button class="btn btn-primary">Beenden</button>
          <button type="button" class="btn" @click="stopping = undefined">Abbrechen</button>
        </div>
      </form>
    </BaseDialog>
  </section>
</template>

<style scoped>
.text { min-width: 16rem; white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
