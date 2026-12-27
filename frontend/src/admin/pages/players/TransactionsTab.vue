<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import type { Transaction } from '@/lib/types'
import { adminApi } from '../../api'
import { formatStamp } from '../../dates'
import { useTyping } from '../../lists'
import { useAdmin } from '../../store'
import type { PlayerBalance } from '../../types'

const PAGE = 50
const props = defineProps<{ id: number; revision: number }>()
const admin = useAdmin()
const filter = reactive({ q: '', sign: 0 })
const entries = ref<Transaction[]>()
const balance = ref<PlayerBalance>()
const more = ref(false)
const busy = ref(false)
let latest = 0

async function load(append = false) {
  const wanted = ++latest
  busy.value = true
  const page = await admin.attempt(() => adminApi.playerTransactions(props.id, { q: filter.q.trim(), sign: filter.sign, before: append ? entries.value?.at(-1)?.id : undefined }))
  if (wanted !== latest) return
  busy.value = false
  if (!page) return
  entries.value = append ? [...(entries.value ?? []), ...page] : page
  more.value = page.length === PAGE
}
const now = useTyping(() => filter.q, load)
watch(() => props.revision, async () => {
  void load()
  balance.value = await admin.attempt(() => adminApi.playerBalance(props.id)) ?? balance.value
}, { immediate: true })
</script>

<template>
  <div v-if="balance" class="boxes">
    <section class="box">
      <h2>Einnahmen und Ausgaben</h2>
      <table class="table">
        <thead><tr><th>Zeitraum</th><th class="num">Ein</th><th class="num">Aus</th><th class="num">Ergebnis</th></tr></thead>
        <tbody>
          <tr v-for="span in balance.spans" :key="span.days">
            <td>{{ span.days === 1 ? '24 Stunden' : `${span.days} Tage` }}</td>
            <td class="num amount-in">{{ formatNumber(span.income) }}</td><td class="num amount-out">{{ formatNumber(span.expense) }}</td>
            <td class="num" :class="span.income < span.expense ? 'amount-out' : 'amount-in'">{{ formatNumber(span.income - span.expense) }}</td>
          </tr>
        </tbody>
      </table>
    </section>
    <section class="box">
      <h2>Wofür in den letzten 30 Tagen</h2>
      <div v-if="balance.parts.length" class="scroll parts">
        <table class="table">
          <thead><tr><th>Art</th><th class="num">Ein</th><th class="num">Aus</th><th class="num">Buchungen</th></tr></thead>
          <tbody>
            <tr v-for="part in balance.parts" :key="part.label">
              <td>{{ part.label }}</td><td class="num">{{ part.income ? formatNumber(part.income) : '–' }}</td><td class="num">{{ part.expense ? formatNumber(part.expense) : '–' }}</td><td class="num">{{ formatNumber(part.count) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="muted">Keine Buchungen.</p>
    </section>
  </div>
  <form class="actions" @submit.prevent="now">
    <input v-model="filter.q" class="input find" type="search" placeholder="Grund suchen" aria-label="Grund suchen" />
    <select v-model="filter.sign" class="input kind" aria-label="Richtung" @change="load()"><option :value="0">Alle Buchungen</option><option :value="1">Nur Einnahmen</option><option :value="-1">Nur Ausgaben</option></select>
  </form>
  <div v-if="entries?.length" class="scroll">
    <table class="table">
      <thead><tr><th>Zeit</th><th>Grund</th><th class="num">Betrag</th><th class="num">Kontostand</th></tr></thead>
      <tbody>
        <tr v-for="entry in entries" :key="entry.id">
          <td>{{ formatStamp(entry.createdAt) }}</td>
          <td>{{ entry.reason }}</td>
          <td class="num" :class="entry.amount < 0 ? 'amount-out' : 'amount-in'">{{ entry.amount > 0 ? '+' : '' }}{{ formatNumber(entry.amount) }}</td>
          <td class="num">{{ formatNumber(entry.balanceAfter) }}</td>
        </tr>
      </tbody>
    </table>
  </div>
  <p v-else-if="entries" class="empty">{{ filter.q || filter.sign ? 'Keine Buchung passt dazu.' : 'Keine Kontobewegungen.' }}</p>
  <p v-if="more" class="empty"><button type="button" class="btn" :disabled="busy" @click="load(true)">Ältere laden</button></p>
</template>

<style scoped>
.find { flex: 0 1 260px; }
.kind { width: auto; }
.parts { max-height: 260px; overflow: auto; }
</style>
