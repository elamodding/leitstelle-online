<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { Account } from '../../types'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const currency = ref<'CREDITS' | 'PREMIUM'>('CREDITS')
const mode = ref<'ADD' | 'SUBTRACT' | 'SET'>('ADD')
const amount = ref<number | ''>('')
const reason = ref('')
const busy = ref(false)
const valid = computed(() => amount.value !== '' && Number.isInteger(amount.value) && amount.value >= 0 && reason.value.trim() !== '')
const balance = computed(() => (currency.value === 'CREDITS' ? props.account.credits : props.account.premiumCurrency))

async function book() {
  if (!valid.value || amount.value === '') return
  const body = { currency: currency.value, mode: mode.value, amount: amount.value, reason: reason.value.trim() }
  busy.value = true
  if (await admin.run('Buchung gespeichert', () => adminApi.money(props.account.id, body))) {
    amount.value = ''
    reason.value = ''
    emit('changed')
  }
  busy.value = false
}
</script>

<template>
  <form class="box" @submit.prevent="book">
    <h2>Geld buchen</h2>
    <div class="fields">
      <label class="field">Währung
        <select v-model="currency" class="input"><option value="CREDITS">Credits</option><option value="PREMIUM">Premiumwährung</option></select>
      </label>
      <label class="field">Buchungsart
        <select v-model="mode" class="input"><option value="ADD">Gutschreiben</option><option value="SUBTRACT">Abziehen</option><option value="SET">Kontostand setzen</option></select>
      </label>
      <label class="field">Betrag <input v-model.number="amount" class="input" type="number" min="0" max="1000000000000" step="1" required /></label>
      <label class="field full">Begründung (Pflicht) <input v-model="reason" class="input" maxlength="200" required /></label>
    </div>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !valid">Buchen</button>
      <span class="muted">Kontostand: {{ formatNumber(balance) }}</span>
    </div>
  </form>
</template>
