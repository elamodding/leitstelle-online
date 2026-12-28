<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ApiError, request } from '@/lib/api'
import { cents, euro } from './goal'
import type { PayPalOffer } from './types'

/** Betrag wählen, bestätigt wird bei PayPal. */
const { offer } = defineProps<{ offer: PayPalOffer }>()
const picked = ref<number | 'own'>(offer.amounts[Math.floor((offer.amounts.length - 1) / 2)] ?? 'own')
const own = ref('')
const busy = ref(false)
const problem = ref('')
const amount = computed(() => (picked.value === 'own' ? cents(own.value) : picked.value * 100))
const fits = computed(() => amount.value !== undefined && amount.value >= offer.least && amount.value <= offer.most)

async function donate() {
  if (!fits.value) return void (problem.value = `Gib einen Betrag von ${euro(offer.least)} bis ${euro(offer.most)} ein.`)
  busy.value = true
  problem.value = ''
  try {
    location.assign((await request<{ url: string }>('POST', '/api/v1/donation/paypal', { cents: amount.value })).url)
  } catch (e) {
    busy.value = false
    problem.value = e instanceof ApiError ? e.message : 'Das hat nicht geklappt. Bitte versuch es noch einmal.'
  }
}
/** Mit „Zurück“ zeigt der Browser die Seite so, wie sie beim Verlassen war, also mit gesperrtem Knopf. */
const back = (e: PageTransitionEvent) => { if (e.persisted) busy.value = false }
onMounted(() => addEventListener('pageshow', back))
onUnmounted(() => removeEventListener('pageshow', back))
</script>

<template>
  <form class="sheet paypal" @submit.prevent="donate">
    <h3>PayPal</h3>
    <p v-if="offer.test" class="notice">Testbetrieb: Hier fließt kein echtes Geld.</p>
    <fieldset>
      <legend>Betrag</legend>
      <label v-for="euros in offer.amounts" :key="euros" class="choice"><input v-model="picked" type="radio" name="betrag" :value="euros" /> {{ euro(euros * 100) }}</label>
      <label v-if="offer.amounts.length" class="choice"><input v-model="picked" type="radio" name="betrag" value="own" /> Anderer Betrag</label>
    </fieldset>
    <label v-if="picked === 'own'" class="field">Betrag in Euro <input v-model="own" class="input" inputmode="decimal" maxlength="12" placeholder="15,00" autocomplete="off" /></label>
    <p v-if="problem" class="error" role="alert">{{ problem }}</p>
    <div class="actions"><button class="btn btn-primary" :disabled="busy">{{ busy ? 'PayPal wird geöffnet …' : fits ? `${euro(amount!)} mit PayPal spenden` : 'Mit PayPal spenden' }}</button></div>
    <p class="muted">Den Betrag bestätigst du auf der Seite von PayPal. Komm danach hierher zurück, erst dann wird abgebucht. Es ist eine einmalige Spende, kein Abo.</p>
  </form>
</template>

<style scoped>
.paypal { display: grid; gap: 12px; padding: 16px; }
h3 { font-size: 19px; }
fieldset { display: flex; flex-wrap: wrap; gap: 8px; margin: 0; padding: 0; border: 0; }
legend { margin-bottom: 6px; padding: 0; font-weight: 600; }
.choice { display: flex; gap: 8px; align-items: center; min-height: 44px; padding: 0 14px; border: 1px solid var(--line); border-radius: var(--radius); cursor: pointer; }
.choice:has(input:checked) { border-color: var(--brand-red); box-shadow: inset 0 0 0 1px var(--brand-red); }
.choice:has(input:focus-visible) { outline: 2px solid var(--brand-red); outline-offset: 2px; }
.choice input { accent-color: var(--brand-red); }
.field { max-width: 220px; }
.notice { font-weight: 600; }
.error { padding: 8px 10px; color: #fff; background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); }
</style>
