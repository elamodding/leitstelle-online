<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { DonationState } from '../types'
import { useUnsaved } from '../unsaved'
import ConfirmButton from './ConfirmButton.vue'

const { state } = defineProps<{ state: DonationState }>()
const emit = defineEmits<{ saved: [state: DonationState] }>()
const admin = useAdmin()
const busy = ref(false)
const form = reactive({ active: false, test: false, clientId: '', secret: '', brand: '', amounts: '' })
const original = ref('')
const changed = computed(() => JSON.stringify(form) !== original.value)
useUnsaved(() => changed.value)
watch(() => state.paypal, ({ active, test, clientId, brand, amounts }) => {
  Object.assign(form, { active, test, clientId, secret: '', brand, amounts: amounts.join(', ') })
  original.value = JSON.stringify(form)
}, { immediate: true })
/** Das gespeicherte Secret gilt nur für dieselbe Client-ID in derselben Umgebung. */
const kept = computed(() => state.paypal.hasSecret && form.clientId.trim() === state.paypal.clientId && form.test === state.paypal.test)
const amounts = computed(() => form.amounts.split(/[,;\s]+/).filter(Boolean).map(Number))

async function act(text: string, action: () => Promise<DonationState>) {
  let fresh: DonationState | undefined
  busy.value = true
  const ok = await admin.run(text, async () => { fresh = await action() })
  busy.value = false
  if (ok && fresh) emit('saved', fresh)
}
const save = () => amounts.value.some((a) => !Number.isInteger(a))
  ? admin.notify('Die Vorschläge sind ganze Euro, getrennt durch Kommas')
  : act('PayPal gespeichert', () => adminApi.saveDonationPaypal({ ...form, amounts: amounts.value }))
</script>

<template>
  <form class="box" :inert="busy" @submit.prevent="save">
    <h2>PayPal</h2>
    <p>
      <span class="tag" :class="{ 'tag-good': state.paypal.active }">{{ state.paypal.active ? (state.paypal.test ? 'Testbetrieb' : 'eingeschaltet') : 'aus' }}</span>
      Besucher wählen einen Betrag und bestätigen ihn auf der Seite von PayPal. Das Geld geht direkt auf dein PayPal-Konto.
    </p>
    <details>
      <summary>So bekommst du die Zugangsdaten</summary>
      <ol>
        <li>Für echte Zahlungen verlangt PayPal ein Geschäftskonto. Frag vorher beim Kundendienst, ob du damit als Privatperson freiwillige Spenden ohne Gegenleistung sammeln darfst.</li>
        <li>Melde dich mit diesem Konto im <a href="https://developer.paypal.com/dashboard/applications/live" target="_blank" rel="noopener noreferrer">Entwicklerbereich von PayPal</a> an und öffne „Apps &amp; Credentials“.</li>
        <li>„Live“ steht für echtes Geld, „Sandbox“ für die Testumgebung. Leg mit „Create App“ eine App an.</li>
        <li>Kopier Client-ID und Secret hierher. Beides gehört nur in dieses Formular, schick es niemandem.</li>
      </ol>
    </details>
    <label class="field">Client-ID <input v-model="form.clientId" class="input" autocomplete="off" spellcheck="false" maxlength="200" required /></label>
    <label class="field">Secret <input v-model="form.secret" class="input" type="password" autocomplete="off" maxlength="200" :required="!kept" :placeholder="kept ? 'gespeichert, nur zum Ändern ausfüllen' : ''" /></label>
    <label class="field">Name auf der Seite von PayPal <input v-model="form.brand" class="input" maxlength="60" required /></label>
    <p class="muted">Dieser Name steht nur auf der Bezahlseite. In der E-Mail und in der Kontoübersicht des Spenders kann PayPal den Namen und die E-Mail-Adresse deines Kontos zeigen. Spende dir vor dem Öffnen selbst einen kleinen Betrag von einem anderen Konto, dann siehst du genau, was andere sehen.</p>
    <label class="field">Vorschläge in ganzen Euro, durch Kommas getrennt <input v-model="form.amounts" class="input" maxlength="60" placeholder="5, 10, 25" /></label>
    <p class="muted">Höchstens sechs. Einen eigenen Betrag von 1 bis 1.000 Euro kann jeder eingeben.</p>
    <label class="check"><input v-model="form.test" type="checkbox" /> Testumgebung, es fließt kein echtes Geld</label>
    <label class="check"><input v-model="form.active" type="checkbox" /> Auf der Spendenseite anbieten</label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !changed">PayPal speichern</button>
      <ConfirmButton v-if="state.paypal.hasSecret" title="PayPal entfernen" text="Client-ID und Secret werden gelöscht, auf der Spendenseite verschwindet PayPal. Wer gerade bei PayPal bestätigt, kann nicht mehr spenden." :disabled="busy" @confirm="act('PayPal entfernt', adminApi.removeDonationPaypal)">Entfernen</ConfirmButton>
    </div>
    <p class="muted">Beim Einschalten prüft das Spiel den Zugang bei PayPal. Das Secret wird auf dem Server gespeichert und nie wieder angezeigt.</p>
  </form>
</template>

<style scoped>
ol { display: grid; gap: 6px; margin: 8px 0 0; padding-left: 20px; }
summary { cursor: pointer; }
</style>
