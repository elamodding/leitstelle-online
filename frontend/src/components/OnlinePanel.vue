<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { Online } from '@/lib/types'
import BarChart from './BarChart.vue'
import RankMark from './RankMark.vue'

/** Wer gerade spielt. Lädt sich neu, solange das Fenster offen ist. */
const REFRESH = 20_000
const game = useGame()
const data = ref<Online>()
const failed = ref(false)
const text = ref('')
let timer: ReturnType<typeof setInterval> | undefined

async function load(quiet = false) {
  if (quiet && document.hidden) return
  try {
    data.value = await api.online()
    failed.value = false
  } catch {
    failed.value = true
  }
}
onMounted(() => {
  void load()
  timer = setInterval(() => void load(true), REFRESH)
})
onBeforeUnmount(() => clearInterval(timer))

const list = computed(() => {
  const needle = text.value.trim().toLowerCase()
  return (data.value?.list ?? []).filter((p) => `${p.name} ${p.alliance ?? ''}`.toLowerCase().includes(needle))
})
const clock = new Intl.DateTimeFormat('de-DE', { hour: 'numeric' })
const hours = computed(() => (data.value?.hours ?? []).map((h) => ({ label: clock.format(new Date(h.at)), name: `ab ${clock.format(new Date(h.at))}`, value: h.online })))
</script>

<template>
  <template v-if="data">
    <section>
      <p class="hero"><strong>{{ formatNumber(data.count) }}</strong> {{ data.count === 1 ? 'Spieler ist' : 'Spieler sind' }} gerade online</p>
      <dl class="tiles">
        <div><dt>In den letzten 24 Stunden</dt><dd>{{ formatNumber(data.today) }}</dd></div>
        <div><dt>Registriert</dt><dd>{{ formatNumber(data.players) }}</dd></div>
        <div><dt>Meiste zugleich, {{ formatDateTime(data.peak.at) }}</dt><dd>{{ formatNumber(data.peak.online) }}</dd></div>
      </dl>
    </section>
    <section>
      <input v-if="data.list.length > 12" v-model="text" class="input" type="search" placeholder="Name oder Verbund" aria-label="Spieler suchen" />
      <ul>
        <li v-for="p in list" :key="p.userId" :class="{ own: p.userId === game.me?.id }">
          <i aria-hidden="true" /><button class="link name" :title="`Profil von ${p.name}`" @click="game.dialog = { kind: 'player', id: p.userId }">{{ p.name }}</button> <RankMark :points="p.points" :staff="p.staff" named />
          <span v-if="p.alliance" class="muted">[{{ p.alliance }}]{{ p.comrade && p.userId !== game.me?.id ? ' dein Verbund' : '' }}</span>
        </li>
      </ul>
      <p v-if="!list.length && text" class="muted">Niemand mit diesem Namen ist online.</p>
      <p v-if="data.hidden" class="muted">{{ data.hidden === 1 ? 'Ein weiterer Spieler möchte' : `${data.hidden} weitere Spieler möchten` }} hier nicht namentlich stehen. Das stellst du für dich unter „Einstellungen“ ein.</p>
    </section>
    <BarChart title="Spieler zugleich, letzte 24 Stunden" unit="Spieler" :bars="hours" />
    <p v-if="failed" class="muted" role="status">Die Liste ließ sich gerade nicht erneuern.</p>
  </template>
  <p v-else-if="failed" class="empty">Die Liste ist gerade nicht erreichbar. <button class="btn btn-small" @click="load()">Erneut versuchen</button></p>
  <p v-else class="empty">Wird geladen …</p>
</template>

<style scoped>
section { display: grid; gap: 10px; min-width: 0; }
.hero strong { margin-right: 6px; color: #fff; font-size: 34px; line-height: 1; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 8px; margin: 0; }
.tiles div { padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; color: #fff; font-size: 17px; font-weight: 600; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(280px, 100%), 1fr)); gap: 4px; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 7px; min-width: 0; padding: 7px 10px; background: var(--surface-2); border-radius: var(--radius); }
.own { background: var(--surface-3); }
.name { color: #fff; font-weight: 600; overflow-wrap: anywhere; }
i { width: 8px; height: 8px; border-radius: 50%; background: #58b368; }
</style>
