<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import TimeChart from '../../charts/TimeChart.vue'
import { gigabytes, heapGb, memoryAdvice, memoryRows, size } from '../../server'
import { useAdmin } from '../../store'
import type { ServerFacts, ServerUsage, UsageSample } from '../../types'

/** Auslastung des Servers jetzt und im Verlauf. */
const props = defineProps<{ facts?: ServerFacts }>()
const PERIODS = [{ days: 1, label: '24 Stunden' }, { days: 7, label: '7 Tage' }, { days: 30, label: '30 Tage' }, { days: 90, label: '90 Tage' }]
const PAUSE_MS = 30_000
const admin = useAdmin()
const days = ref(1)
const usage = ref<ServerUsage>()
const busy = ref(false)
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

async function load() {
  clearTimeout(timer)
  const wanted = days.value
  if (!document.hidden || !usage.value) {
    // Beim Nachladen ohne Fehlermeldung, ein Neustart des Spiels ist hier nichts Ungewöhnliches.
    const next = usage.value ? await adminApi.serverUsage(wanted).catch(() => undefined) : await admin.attempt(() => adminApi.serverUsage(wanted))
    if (next && wanted === days.value) usage.value = next
  }
  clearTimeout(timer)
  if (!closed) timer = setTimeout(load, PAUSE_MS)
}
onMounted(load)
watch(days, load)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})
async function clean() {
  busy.value = true
  const now = await admin.attempt(adminApi.serverClean)
  busy.value = false
  if (!now || !usage.value) return
  const freed = usage.value.now.heap - now.heap
  usage.value.now = now
  admin.notify(freed > 0 ? `${size(freed)} freigegeben` : 'Es gab nichts freizugeben')
}

const now = computed(() => usage.value?.now)
const series = (value: (s: UsageSample) => number | undefined) => (usage.value?.samples ?? [])
  .flatMap((s) => { const v = value(s); return v === undefined ? [] : [{ at: s.at, value: Math.round(v * 100) / 100 }] })
const GB = 2 ** 30
const cpu = computed(() => series((s) => s.cpu))
const memory = computed(() => series((s) => s.memory / GB))
const heap = computed(() => series((s) => s.heap / GB))
const disk = computed(() => series((s) => s.disk / GB))
const database = computed(() => series((s) => s.database / GB))
const meters = computed(() => !now.value ? [] : [
  { label: 'Prozessor', used: now.value.cpu ?? 0, total: 100, text: now.value.cpu === undefined ? 'unbekannt' : `${formatNumber(Math.round(now.value.cpu))} %` },
  { label: 'Arbeitsspeicher', used: now.value.memory, total: now.value.memoryTotal, text: `${gigabytes(now.value.memory)} von ${gigabytes(now.value.memoryTotal)} GB` },
  { label: 'Speicher des Spiels', used: now.value.heap, total: now.value.heapMax, text: `${gigabytes(now.value.heap)} von ${gigabytes(now.value.heapMax)} GB` },
  { label: 'Festplatte', used: now.value.disk, total: now.value.diskTotal, text: `${gigabytes(now.value.disk)} von ${gigabytes(now.value.diskTotal)} GB` },
])
const services = computed(() => (props.facts ? memoryRows(props.facts) : []))
const advice = computed(() => (props.facts ? memoryAdvice(props.facts.ramGb) : undefined))
const fitting = computed(() => props.facts !== undefined && advice.value !== undefined
  && heapGb(props.facts.appHeap) === advice.value.app && heapGb(props.facts.routingHeap) === advice.value.routing)
</script>

<template>
  <div v-if="usage && now">
    <div class="boxes">
      <section class="box">
        <h2>Jetzt</h2>
        <div v-for="m in meters" :key="m.label" class="meter">
          <div class="meter-head"><span>{{ m.label }}</span><strong>{{ m.text }}</strong></div>
          <meter min="0" :max="m.total" :high="m.total * 0.85" :low="m.total * 0.85" optimum="0" :value="m.used" :aria-label="m.label">{{ m.text }}</meter>
        </div>
        <div class="actions"><button type="button" class="btn" :disabled="busy" @click="clean">Speicher des Spiels aufräumen</button></div>
        <p class="muted">Das geht im laufenden Betrieb. Java belegt Speicher auf Vorrat, ein hoher Wert beim Spiel ist deshalb normal.</p>
      </section>
      <section v-if="facts" class="box">
        <h2>Arbeitsspeicher je Dienst</h2>
        <dl v-if="services.length" class="facts">
          <template v-for="s in services" :key="s.key"><dt>{{ s.label }}</dt><dd>{{ size(s.bytes) }}</dd></template>
        </dl>
        <p v-else class="muted">Die Werte je Dienst erscheinen nach dem nächsten Update.</p>
        <p class="muted">Darin steckt auch der Zwischenspeicher für Dateien, den das System bei Bedarf hergibt.</p>
        <p v-if="advice">
          Eingestellt sind {{ heapGb(facts.appHeap) }} GB für das Spiel und {{ heapGb(facts.routingHeap) }} GB für das Routing.
          <template v-if="fitting">Das passt zu den {{ formatNumber(facts.ramGb) }} GB dieses Servers.</template>
          <template v-else>Für {{ formatNumber(facts.ramGb) }} GB empfehlen sich {{ advice.app }} GB und {{ advice.routing }} GB, für ganz Deutschland braucht das Routing 6 GB.</template>
        </p>
        <div class="actions"><button type="button" class="btn" @click="admin.go('server', 'leistung')">Speicher einstellen</button></div>
      </section>
      <section class="box">
        <h2>Datenbank</h2>
        <p>Insgesamt {{ size(now.database) }}. Die größten Tabellen:</p>
        <dl class="facts">
          <template v-for="t in usage.tables" :key="t.name"><dt>{{ t.name }}</dt><dd>{{ size(t.size) }}</dd></template>
        </dl>
      </section>
    </div>
    <div class="tabbar periods" role="group" aria-label="Zeitraum">
      <button v-for="p in PERIODS" :key="p.days" type="button" :aria-pressed="days === p.days" @click="days = p.days">{{ p.label }}</button>
    </div>
    <p v-if="usage.samples.length < 2" class="muted">Der Verlauf füllt sich alle fünf Minuten.</p>
    <div v-else class="charts">
      <TimeChart title="Prozessor (%)" unit="%" kind="line" zero :data="cpu" />
      <TimeChart title="Arbeitsspeicher (GB)" unit="GB" kind="line" zero :data="memory" />
      <TimeChart title="Speicher des Spiels (GB)" unit="GB" kind="line" zero :data="heap" />
      <TimeChart title="Festplatte (GB)" unit="GB" kind="line" zero :data="disk" />
      <TimeChart title="Datenbank (GB)" unit="GB" kind="line" zero :data="database" />
    </div>
  </div>
</template>

<style scoped>
.periods { margin: 14px 0; }
.meter { margin-bottom: 0.75rem; }
.meter-head { display: flex; justify-content: space-between; gap: 0.5rem; flex-wrap: wrap; }
meter { width: 100%; height: 0.75rem; }
.charts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 26rem), 1fr)); gap: 1rem; }
</style>
