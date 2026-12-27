<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import { useBank } from '@/lists'
import BaseDialog from './BaseDialog.vue'

/** Kredit bei der Bank des Spiels aufnehmen und zurückzahlen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const bank = useBank()
const busy = ref(false)
onMounted(() => void bank.load())
const credit = computed(() => bank.data?.credit)
const max = computed(() => bank.data?.max ?? 0)
const amount = ref(0)
const days = ref(14)
watch(max, (value) => (amount.value = Math.min(Math.max(amount.value || Math.round(value / 2000) * 1000, 1000), value)), { immediate: true })
const term = computed(() => bank.data?.terms.find((t) => t.days === days.value))
const interest = computed(() => Math.round(amount.value * (term.value?.percent ?? 0) / 100))
const rate = computed(() => Math.ceil((amount.value + interest.value) / days.value))
const valid = computed(() => Number.isInteger(amount.value) && amount.value >= 1000 && amount.value <= max.value)
const percent = (value: number) => `${value.toLocaleString('de-DE')} %`
const done = computed(() => (credit.value ? Math.round(100 * (1 - credit.value.remaining / (credit.value.amount + credit.value.interest + credit.value.fees))) : 0))

async function act(action: Parameters<typeof bank.change>[0], text: string) {
  busy.value = true
  const ok = await bank.change(action)
  busy.value = false
  if (ok) game.toast(text, 'success')
}
const take = () => act(() => api.takeCredit(amount.value, days.value), `${formatNumber(amount.value)} Credits sind auf deinem Konto`)
function payOff() {
  const sum = credit.value?.payoff
  if (sum !== undefined) void act(() => api.payOffCredit(sum), 'Kredit zurückgezahlt')
}
</script>

<template>
  <BaseDialog title="Bank" @close="emit('close')">
    <div v-if="bank.data" class="body">
      <template v-if="credit">
        <p>Dein Kredit über <strong>{{ formatNumber(credit.amount) }} Credits</strong> läuft seit {{ formatDateTime(credit.takenAt) }}.</p>
        <div class="progress" role="progressbar" :aria-valuenow="done" aria-valuemin="0" aria-valuemax="100" aria-label="Zurückgezahlt"><i :style="{ width: `${done}%` }" /></div>
        <dl>
          <dt>Noch offen</dt><dd>{{ formatNumber(credit.remaining) }}</dd>
          <dt>Rate je Tag</dt><dd>{{ formatNumber(credit.rate) }}</dd>
          <dt>Nächste Rate</dt><dd>{{ formatDateTime(credit.nextAt) }}</dd>
          <template v-if="credit.arrears"><dt>Davon im Rückstand</dt><dd class="late">{{ formatNumber(credit.arrears) }}</dd></template>
          <template v-if="credit.fees"><dt>Gebühren</dt><dd>{{ formatNumber(credit.fees) }}</dd></template>
        </dl>
        <p>Alles auf einmal kostet heute <strong>{{ formatNumber(credit.payoff) }} Credits</strong>. Die Zinsen für die übrigen Tage sparst du dir.</p>
        <button class="btn btn-primary" :disabled="busy || game.funds < credit.payoff" @click="payOff">Jetzt ganz zurückzahlen</button>
        <p class="muted">Bis dahin kannst du nichts an die Verbundskasse spenden und keine Fahrzeuge an Mitglieder verkaufen oder von ihnen kaufen. Deckt dein Konto eine Rate nicht, wird der Rest am nächsten Tag mit abgebucht. Fahrzeuge und Gebäude nimmt dir die Bank nie weg.</p>
      </template>
      <p v-else-if="bank.data.reason">{{ bank.data.reason }}</p>
      <form v-else @submit.prevent="take">
        <p>Die Bank leiht dir Credits, zum Beispiel für die nächste Wache. Zurück zahlst du jeden Tag eine Rate, die von selbst abgebucht wird. Mit jedem fertigen Gebäude leiht sie dir mehr.</p>
        <label>Betrag, bis zu {{ formatNumber(max) }} Credits
          <span class="row"><input v-model.number="amount" type="range" min="1000" :max="max" step="1000" aria-label="Betrag wählen" /><input v-model.number="amount" class="input" type="number" min="1000" :max="max" aria-label="Betrag eingeben" /></span></label>
        <fieldset>
          <legend>Laufzeit</legend>
          <label v-for="t in bank.data.terms" :key="t.days" class="term"><input v-model="days" type="radio" name="term" :value="t.days" /><span>{{ t.days }} Tage<small class="muted">{{ percent(t.percent) }} Zinsen</small></span></label>
        </fieldset>
        <dl>
          <dt>Zinsen</dt><dd>{{ formatNumber(interest) }}</dd>
          <dt>Zurück insgesamt</dt><dd>{{ formatNumber(amount + interest) }}</dd>
          <dt>Rate je Tag</dt><dd>{{ formatNumber(rate) }}</dd>
        </dl>
        <button class="btn btn-primary" :disabled="busy || !valid">{{ formatNumber(amount || 0) }} Credits leihen</button>
        <p class="muted">Solange du abzahlst, sind Spenden an die Verbundskasse sowie Kauf und Verkauf unter Mitgliedern gesperrt. Fehlt Geld für eine Rate, kostet der offene Teil {{ percent(bank.data.lateFee) }} Gebühr am Tag, zusammen höchstens 10 % des Kredits.</p>
      </form>
    </div>
    <p v-else class="empty">Lädt …</p>
  </BaseDialog>
</template>

<style scoped>
.body, form { display: grid; gap: 14px; }
.body { padding: 18px; }
label { display: grid; gap: 6px; font-weight: 600; }
.row { display: flex; gap: 12px; align-items: center; }
.row input[type=range] { flex: 1; min-width: 0; }
.row .input { width: 130px; font-weight: 400; }
fieldset { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin: 0; padding: 0; border: 0; }
legend { margin-bottom: 6px; padding: 0; font-weight: 600; }
.term { display: flex; gap: 8px; align-items: center; padding: 8px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
.term:has(:checked) { border-color: var(--accent); }
small { display: block; font-weight: 400; }
dl { display: grid; grid-template-columns: 1fr auto; gap: 6px 16px; margin: 0; }
dd { margin: 0; text-align: right; font-variant-numeric: tabular-nums; }
.late { color: var(--brand-red); font-weight: 600; }
.progress { height: 8px; background: var(--surface-3); border-radius: 4px; overflow: hidden; }
.progress i { display: block; height: 100%; background: var(--brand-red); }
.btn { justify-self: start; }
</style>
