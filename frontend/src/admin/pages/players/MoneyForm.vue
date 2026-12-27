<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { Account } from '../../types'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const mode = ref<'ADD' | 'SUBTRACT' | 'SET'>('ADD')
const amount = ref<number | ''>('')
const reason = ref('')
const busy = ref(false)
/** Übliche Beträge zum Anklicken. */
const AMOUNTS = [10_000, 50_000, 100_000, 500_000, 1_000_000]
const valid = computed(() => amount.value !== '' && Number.isInteger(amount.value) && amount.value >= 0 && reason.value.trim() !== '')

async function book() {
  if (!valid.value || amount.value === '') return
  const body = { mode: mode.value, amount: amount.value, reason: reason.value.trim() }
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
    <h2>Credits buchen</h2>
    <div class="fields">
      <label class="field">Buchungsart
        <select v-model="mode" class="input"><option value="ADD">Gutschreiben</option><option value="SUBTRACT">Abziehen</option><option value="SET">Kontostand setzen</option></select>
      </label>
      <label class="field">Betrag <input v-model.number="amount" class="input" type="number" min="0" max="1000000000000" step="1" required /></label>
      <label class="field full">Begründung (Pflicht) <input v-model="reason" class="input" maxlength="200" required /></label>
    </div>
    <div class="chips" role="group" aria-label="Übliche Beträge">
      <button v-for="value in AMOUNTS" :key="value" type="button" class="btn btn-small" :aria-pressed="amount === value" @click="amount = value">{{ formatNumber(value) }}</button>
    </div>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !valid">Buchen</button>
      <span class="muted">Kontostand: {{ formatNumber(account.credits) }}</span>
    </div>
  </form>
</template>
