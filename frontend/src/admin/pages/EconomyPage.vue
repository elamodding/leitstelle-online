<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import PageTitle from '../components/PageTitle.vue'
import SettingsForm from '../components/SettingsForm.vue'
import TabBar from '../components/TabBar.vue'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { Economy } from '../types'

const admin = useAdmin()
const data = ref<Economy>()
const { tabs, tab, rest, open } = useTab('wirtschaft')
const order = ref<'created' | 'expired'>('created')
/** Anteil der Einsätze, die niemand rechtzeitig angefahren hat. */
const share = (part: number, whole: number) => (whole ? part / whole : 0)
const percent = (value: number) => `${Math.round(value * 100)} %`
const templates = computed(() => {
  const list = [...(data.value?.templates ?? [])]
  return order.value === 'created' ? list
    : list.sort((a, b) => share(b.expired, b.created) - share(a.expired, a.created) || b.created - a.created)
})

/** Ränge, die niemand hat, füllen sonst den ganzen Bildschirm mit Nullen. */
const earning = computed(() => data.value?.income.filter((row) => row.players || row.credits) ?? [])

onMounted(async () => (data.value = await admin.attempt(adminApi.economy)))
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="tabs" :tab="tab" @open="open($event as typeof tab)" />
    <template v-if="data">
      <SettingsForm v-if="tab === 'einstellungen'" right="ECONOMY_EDIT" :settings="data.settings" :focus="rest" :save="adminApi.saveEconomy" @saved="data.settings = $event" />
      <template v-else-if="tab === 'einnahmen'">
      <p class="muted">Vergütungen für Einsätze und Transporte der letzten sieben Tage. Eine aktive Stunde ist eine Stunde, in der ein Spieler etwas verdient hat. Ränge ohne Spieler fehlen in der Liste.</p>
      <div class="scroll">
        <table class="table">
          <thead><tr><th>Rang</th><th class="num">Spieler</th><th class="num">Credits</th><th class="num">Aktive Stunden</th><th class="num">Credits je Stunde</th></tr></thead>
          <tbody>
            <tr v-for="row in earning" :key="row.rankId">
              <td>{{ row.label }}</td><td class="num">{{ formatNumber(row.players) }}</td><td class="num">{{ formatNumber(row.credits) }}</td>
              <td class="num">{{ formatNumber(row.activeHours) }}</td><td class="num"><strong>{{ formatNumber(row.creditsPerHour) }}</strong></td>
            </tr>
          </tbody>
        </table>
      </div>
      </template>
      <template v-else>
      <div class="page-head">
        <h2>Einsatzvorlagen der letzten 30 Tage</h2>
        <label class="actions">Sortieren
          <select v-model="order" class="input"><option value="created">nach Häufigkeit</option><option value="expired">nach Anteil der verfallenen</option></select>
        </label>
      </div>
      <div class="scroll list">
        <table class="table">
          <thead><tr><th>Einsatz</th><th class="num">Entstanden</th><th class="num">Angefahren</th><th class="num">Abgeschlossen</th><th class="num">Verfallen</th></tr></thead>
          <tbody>
            <tr v-for="row in templates" :key="row.key">
              <td>{{ row.keyword }}</td><td class="num">{{ formatNumber(row.created) }}</td><td class="num">{{ percent(share(row.handled, row.created)) }}</td>
              <td class="num">{{ percent(share(row.done, row.created)) }}</td><td class="num">{{ percent(share(row.expired, row.created)) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
.list { max-height: 60vh; overflow: auto; }
</style>
