<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import PageTitle from '../components/PageTitle.vue'
import SettingsForm from '../components/SettingsForm.vue'
import { formatStamp, fromLocalInput } from '../dates'
import { JOB_LABEL } from '../labels'
import TabBar from '../components/TabBar.vue'
import RightBox from '../components/RightBox.vue'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { SystemOverview } from '../types'
import HardReset from './system/HardReset.vue'
import ServerTasks from './system/ServerTasks.vue'

const REFRESH_MS = 10_000
const admin = useAdmin()
const data = ref<SystemOverview>()
const at = ref('')
const busy = ref(false)
const { tabs, tab, rest, open } = useTab('system')
/** Zurücksetzen darf nur der Owner. */
const shownTabs = computed(() => tabs.filter((t) => !t.owner || admin.isOwner))
const counts = computed(() => ({ warteschlange: data.value?.stuck.length }))
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  data.value = await admin.attempt(adminApi.system) ?? data.value
}
onMounted(() => {
  void load()
  timer = setInterval(() => document.hidden || busy.value || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))

const maintenance = computed(() => {
  const m = data.value?.maintenance
  if (m?.enabled) return 'Der Wartungsmodus ist an. Nur das Team kann spielen.'
  return m?.at ? `Wartung geplant ab ${formatStamp(m.at)}. Die Spieler sehen den Countdown.` : 'Der Server ist für alle offen.'
})
async function setMaintenance(enabled: boolean, start?: string) {
  busy.value = true
  const result = await admin.attempt(() => adminApi.setMaintenance(enabled, start))
  busy.value = false
  if (!result || !data.value) return
  data.value.maintenance = result
  at.value = ''
}
async function restart() {
  const result = await admin.attempt(adminApi.restartJobs)
  if (!result) return
  admin.notify(`${formatNumber(result.count)} Aufgaben neu gestartet`)
  await load()
}
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="shownTabs" :tab="tab" :counts="counts" @open="open($event as typeof tab)" />
    <template v-if="data">
      <div v-if="tab === 'wartung'" class="boxes">
        <section class="box">
          <h2>Wartungsmodus</h2>
          <p role="status">{{ maintenance }}</p>
          <RightBox right="SYSTEM_MAINTENANCE">
          <div class="actions">
            <button v-if="data.maintenance.enabled || data.maintenance.at" class="btn btn-primary" :disabled="busy" @click="setMaintenance(false)">{{ data.maintenance.enabled ? 'Wartung beenden' : 'Planung aufheben' }}</button>
            <button v-if="!data.maintenance.enabled" class="btn" :disabled="busy" @click="setMaintenance(true)">Sofort einschalten</button>
          </div>
          <form v-if="!data.maintenance.enabled" class="actions" @submit.prevent="setMaintenance(true, fromLocalInput(at))">
            <label class="field">Beginn planen <input v-model="at" class="input" type="datetime-local" required /></label>
            <button class="btn" :disabled="busy">Planen</button>
          </form>
          </RightBox>
        </section>
      </div>
      <div v-else-if="tab === 'warteschlange'" class="boxes">
        <section class="box">
          <h2>Warteschlange</h2>
          <div class="scroll">
            <table class="table">
              <thead><tr><th>Aufgabe</th><th class="num">Offen</th><th class="num">Überfällig</th><th class="num">Mit Fehler</th></tr></thead>
              <tbody>
                <tr v-for="job in data.jobs" :key="job.type">
                  <td>{{ JOB_LABEL[job.type] ?? job.type }}</td><td class="num">{{ formatNumber(job.count) }}</td><td class="num">{{ formatNumber(job.overdue) }}</td><td class="num">{{ formatNumber(job.failed) }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <details v-if="data.stuck.length">
            <summary>{{ data.stuck.length }} hängende Aufgaben</summary>
            <ul><li v-for="job in data.stuck" :key="job.id">{{ JOB_LABEL[job.type] ?? job.type }}, Nr. {{ job.refId }}, {{ job.attempts }} Versuche, fällig {{ formatStamp(job.runAt) }}<template v-if="job.error">: {{ job.error }}</template></li></ul>
          </details>
          <div v-if="admin.can('SYSTEM_JOBS')" class="actions"><button class="btn" :disabled="!data.stuck.length" @click="restart">Hängende Aufgaben neu starten</button></div>
        </section>
      </div>
      <ServerTasks v-else-if="tab === 'backups'" :tasks="data.tasks" :routing="data.routing" @changed="load" />
      <HardReset v-else-if="tab === 'zuruecksetzen' && admin.isOwner" :parts="data.resetParts" :available="data.tasks.available" :busy="data.tasks.busy" @changed="load" />
      <SettingsForm v-else right="SYSTEM_SETTINGS" :settings="data.settings" :focus="rest" :save="adminApi.saveSystem" @saved="data.settings = $event" />
    </template>
  </section>
</template>

<style scoped>
.actions .field { min-width: 210px; }
ul { margin: 6px 0 0; padding-left: 18px; font-size: 13px; overflow-wrap: anywhere; }
form.actions { align-items: end; }
</style>
