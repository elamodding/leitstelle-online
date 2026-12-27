<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { mergeEntries, refreshEntries, TREASURY_PAGE } from '@/lib/alliance'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { TreasuryEntry } from '@/lib/types'

const game = useGame()
const { busy, update } = useAllianceAction()

const amount = ref<number | ''>('')
const donatable = computed(() =>
  typeof amount.value === 'number' && Number.isInteger(amount.value) && amount.value >= 1 && amount.value <= (game.me?.credits ?? 0))

async function donate() {
  const value = amount.value
  if (!donatable.value || typeof value !== 'number' || !await update(() => api.donate(value))) return
  amount.value = ''
  game.toast(`${formatNumber(value)} Credits gespendet`, 'success')
}

const tax = ref<number | ''>(game.alliance?.taxPercent ?? 0)
watch(() => game.alliance?.taxPercent, (value) => (tax.value = value ?? 0))

async function saveTax() {
  const value = tax.value
  if (typeof value === 'number' && await update(() => api.setTax(value))) game.toast('Abgabe gespeichert', 'success')
}

const entries = ref<TreasuryEntry[]>([])
const more = ref(false)
const loading = ref(false)
let closed = false
onUnmounted(() => (closed = true))

/** Neueste Zeilen holen, ältere geladene bleiben stehen. */
async function refresh() {
  const page = await game.attempt(() => api.treasuryEntries())
  if (!page || closed) return
  const result = refreshEntries(entries.value, page)
  entries.value = result.entries
  if (result.restarted) more.value = page.length === TREASURY_PAGE
}

async function loadMore() {
  loading.value = true
  const page = await game.attempt(() => api.treasuryEntries(entries.value.at(-1)?.id))
  loading.value = false
  if (!page || closed) return
  entries.value = mergeEntries(entries.value, page)
  more.value = page.length === TREASURY_PAGE
}

onMounted(refresh)
watch(() => game.alliance?.treasury, () => void refresh())
</script>

<template>
  <div v-if="game.alliance" class="pane">
    <p>Stand der Verbundskasse: <strong class="balance">{{ formatNumber(game.alliance.treasury) }} Credits</strong></p>
    <p class="muted"><template v-if="game.alliance.taxPercent">Von jeder Einnahme aus Einsätzen, Transporten und Kliniken gehen {{ game.alliance.taxPercent }} % als Abgabe in die Kasse.</template><template v-else>Es ist keine Abgabe eingestellt, die Kasse füllt sich nur durch Spenden und Verbundsgebäude.</template> Belohnungen, Missionen und Verkäufe behält jeder ganz. Im Auszug steht die Abgabe je Mitglied und Tag in einer Zeile, die mitwächst.</p>

    <form class="row" @submit.prevent="donate">
      <label class="row">Spende <input v-model.number="amount" class="input number" type="number" min="1" :max="game.me?.credits ?? 0" step="1" required /></label>
      <button class="btn btn-primary" :disabled="busy || !donatable">Spenden</button>
      <span class="muted">Dein Guthaben: {{ formatNumber(game.me?.credits ?? 0) }} Credits</span>
    </form>

    <form v-if="game.can('FINANCE')" class="row" @submit.prevent="saveTax">
      <label class="row">Abgabe in % <input v-model.number="tax" class="input number" type="number" min="0" max="50" step="1" required /></label>
      <button class="btn" :disabled="busy || tax === game.alliance.taxPercent">Abgabe speichern</button>
    </form>

    <h3>Auszug</h3>
    <div v-if="entries.length" class="scroll">
      <table class="table">
        <thead><tr><th>Datum</th><th>Mitglied</th><th>Buchung</th><th class="num">Betrag</th></tr></thead>
        <tbody>
          <tr v-for="entry in entries" :key="entry.id">
            <td>{{ formatDateTime(entry.createdAt) }}</td>
            <td>{{ entry.member ?? '–' }}</td>
            <td>{{ entry.reason }}</td>
            <td class="num" :class="entry.amount < 0 ? 'out' : 'in'">{{ entry.amount > 0 ? '+' : '' }}{{ formatNumber(entry.amount) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="muted">Noch keine Buchungen.</p>
    <p v-if="more" class="empty"><button class="btn" :disabled="loading" @click="loadMore">Weitere laden</button></p>
  </div>
</template>

<style scoped>
.balance { color: #fff; font-size: 17px; font-variant-numeric: tabular-nums; }
.number { width: 120px; }
.in { color: #69db7c; }
.out { color: #ff8787; }
</style>
