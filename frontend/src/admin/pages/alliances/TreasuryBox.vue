<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import type { AllianceDetail } from '../../types'

const props = defineProps<{ alliance: AllianceDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const booking = reactive({ mode: 'add' as 'add' | 'subtract' | 'set', amount: undefined as number | string | undefined, reason: '' })
const tax = ref(props.alliance.taxPercent)
watch(() => props.alliance.taxPercent, (value) => (tax.value = value))

async function book() {
  const amount = Number(booking.amount)
  const signed = booking.mode === 'subtract' ? -amount : amount
  const done = await admin.run('Kasse gebucht.', () =>
    adminApi.bookTreasury(props.alliance.id, signed, booking.mode === 'set', booking.reason.trim()))
  if (!done) return
  booking.amount = undefined
  booking.reason = ''
  emit('changed')
}

async function saveTax() {
  if (await admin.run('Abgabe geändert.', () => adminApi.setTax(props.alliance.id, tax.value))) emit('changed')
}
</script>

<template>
  <div class="box">
    <h2>Kasse</h2>
    <p>Kassenstand: <strong>{{ formatNumber(alliance.treasury) }} Credits</strong></p>
    <RightBox right="ALLIANCES_MONEY">
    <form class="fields" @submit.prevent="book">
      <label class="field">Art
        <select v-model="booking.mode" class="input">
          <option value="add">Gutschreiben</option>
          <option value="subtract">Abziehen</option>
          <option value="set">Kassenstand setzen</option>
        </select>
      </label>
      <label class="field">Betrag <input v-model="booking.amount" class="input" type="number" min="0" step="1" required /></label>
      <label class="field full">Begründung <input v-model="booking.reason" class="input" required maxlength="200" /></label>
      <div class="actions full"><button class="btn btn-primary" :disabled="!booking.reason.trim()">Buchen</button></div>
    </form>
    <form class="actions" @submit.prevent="saveTax">
      <label class="check">Abgabe in % <input v-model.number="tax" class="input tax" type="number" min="0" max="50" step="1" required /></label>
      <button class="btn" :disabled="tax === alliance.taxPercent">Abgabe ändern</button>
    </form>
    </RightBox>
    <h3>Auszug (letzte 50 Buchungen)</h3>
    <div class="scroll statement">
      <table class="table">
        <thead><tr><th>Zeit</th><th>Mitglied</th><th>Grund</th><th class="num">Betrag</th></tr></thead>
        <tbody>
          <tr v-for="entry in alliance.transactions" :key="entry.id">
            <td>{{ formatDateTime(entry.createdAt) }}</td>
            <td>{{ entry.member ?? '–' }}</td>
            <td>{{ entry.reason }}</td>
            <td class="num" :class="entry.amount < 0 ? 'amount-out' : 'amount-in'">{{ formatNumber(entry.amount) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="!alliance.transactions.length" class="empty">Keine Buchungen.</p>
  </div>
</template>

<style scoped>
.tax { width: 80px; }
.statement { max-height: 320px; overflow: auto; }
</style>
