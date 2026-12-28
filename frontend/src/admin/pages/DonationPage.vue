<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import FormatField from '@/components/FormatField.vue'
import { adminApi } from '../api'
import AddressBox from '../components/AddressBox.vue'
import DonationPayPal from '../components/DonationPayPal.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import { useAdmin } from '../store'
import type { DonationState } from '../types'
import { useUnsaved } from '../unsaved'

const WAYS = 8
const admin = useAdmin()
const state = ref<DonationState>()
const busy = ref(false)
const form = reactive({ open: false, text: '', operator: '', receipts: false, imprint: '', privacy: '', ways: [] as { title: string; text: string; url: string }[], goal: { title: '', target: 0, received: 0, asOf: '' } })
const original = ref('')
const changed = computed(() => !!state.value && JSON.stringify(form) !== original.value)
useUnsaved(() => changed.value)

function show(fresh: DonationState) {
  state.value = fresh
  const { text, operator, receipts, imprint, privacy, ways, goal } = fresh.page
  Object.assign(form, { open: fresh.open, text, operator, receipts, imprint, privacy, ways: ways.map((w) => ({ ...w })), goal: { title: goal?.title ?? '', target: goal?.target ?? 0, received: goal?.received ?? 0, asOf: goal?.asOf ?? '' } })
  original.value = JSON.stringify(form)
}
async function load() {
  const fresh = await admin.attempt(adminApi.donation)
  if (fresh) show(fresh)
}
onMounted(load)
/** Nur die Adresse ist neu, der angefangene Text bleibt stehen. */
async function refreshSite() {
  const fresh = await admin.attempt(adminApi.donation)
  if (fresh && state.value) state.value.site = fresh.site
}
/** Der angefangene Text bleibt auch hier stehen. */
function paypalSaved(fresh: DonationState) {
  if (state.value) state.value = { ...state.value, paypal: fresh.paypal }
}
async function save() {
  const { open, goal, ...page } = form
  let fresh: DonationState | undefined
  busy.value = true
  const ok = await admin.run('Spendenseite gespeichert', async () => { fresh = await adminApi.saveDonation({ open, page: { ...page, goal: goal.target > 0 ? { ...goal, asOf: goal.asOf || undefined } : null } }) })
  busy.value = false
  if (ok && fresh) show(fresh)
}
function move(index: number, by: number) {
  const [way] = form.ways.splice(index, 1)
  if (way) form.ways.splice(index + by, 0, way)
}
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /><span v-if="state" class="tag" :class="state.open ? 'tag-good' : 'tag-bad'">{{ state.open ? 'geöffnet' : 'geschlossen' }}</span></div>
    <template v-if="state">
      <HelpNote>Echtes Geld, freiwillig und ohne Gegenleistung im Spiel. Bezahlt wird bei PayPal oder einem anderen Anbieter, den du hier einträgst. Das Spiel speichert nicht, wer spendet. Ändern kann die Seite nur der Owner. Jede Änderung steht mit ihrem Inhalt im Audit-Log, das auch andere im Team lesen dürfen.</HelpNote>
      <AddressBox :site="state.site" :save="adminApi.donationAddress" :check="adminApi.checkDonation" @saved="refreshSite" @checked="state.site = $event" />
      <DonationPayPal :state="state" @saved="paypalSaved" />
      <form class="parts" :inert="busy" @submit.prevent="save">
        <section class="box">
          <h2>Text</h2>
          <FormatField v-model="form.text" label="Warum und wofür" :rows="8" :maxlength="10000" />
        </section>

        <section class="box">
          <h2>Andere Wege zum Spenden</h2>
          <p v-if="!form.ways.length" class="empty">Noch kein anderer Weg. Hier passt zum Beispiel eine Bankverbindung hin. Ist PayPal oben eingeschaltet, brauchst du keinen.</p>
          <fieldset v-for="(way, i) in form.ways" :key="i">
            <legend>{{ way.title || `Weg ${i + 1}` }}</legend>
            <label class="field">Name <input v-model="way.title" class="input" maxlength="60" required placeholder="Überweisung" /></label>
            <label class="field">Adresse beim Anbieter <input v-model="way.url" class="input" type="url" maxlength="300" placeholder="https://" /></label>
            <label class="field">Angaben zum Abschreiben, zum Beispiel Kontoinhaber, IBAN und Verwendungszweck <textarea v-model="way.text" class="input" rows="3" maxlength="1000" /></label>
            <div class="actions">
              <button type="button" class="btn btn-small" :disabled="i === 0" @click="move(i, -1)">Nach oben</button>
              <button type="button" class="btn btn-small" :disabled="i === form.ways.length - 1" @click="move(i, 1)">Nach unten</button>
              <button type="button" class="btn btn-small" @click="form.ways.splice(i, 1)">Entfernen</button>
            </div>
          </fieldset>
          <div class="actions"><button type="button" class="btn" :disabled="form.ways.length >= WAYS" @click="form.ways.push({ title: '', text: '', url: '' })">Weg hinzufügen</button></div>
        </section>

        <section class="box">
          <h2>Empfänger</h2>
          <label class="field">Wer das Geld bekommt, mit Name und Anschrift oder Kontakt <textarea v-model="form.operator" class="input" rows="4" maxlength="1000" /></label>
          <label class="check"><input v-model="form.receipts" type="checkbox" /> Der Empfänger ist gemeinnützig und stellt Spendenquittungen aus</label>
          <p class="muted">Ohne Haken steht auf der Seite, dass es keine Spendenquittung gibt.</p>
          <label class="field">Adresse des Impressums <input v-model="form.imprint" class="input" type="url" maxlength="300" placeholder="https://" /></label>
          <label class="field">Adresse der Datenschutzerklärung <input v-model="form.privacy" class="input" type="url" maxlength="300" placeholder="https://" /></label>
          <p class="muted">Hast du beides unter „Impressum und Datenschutz“ veröffentlicht, bleiben diese Felder leer. Die Links stehen dann von selbst unten auf der Seite, und hier Eingetragenes zählt nicht mehr. Eine öffentliche Seite, die um Geld bittet, braucht beides.</p>
        </section>

        <section class="box">
          <h2>Ziel</h2>
          <p class="muted">Freiwillig. Den Stand trägst du von Hand nach, auch bei PayPal, denn das Spiel speichert keine Zahlungen. Auf der Seite steht dazu, von welchem Tag er ist. Änderst du den Betrag, gilt er ab heute, wenn du keinen anderen Tag einträgst.</p>
          <label class="field">Zielbetrag in Euro, 0 für kein Ziel <input v-model.number="form.goal.target" class="input" type="number" min="0" max="1000000" step="1" required /></label>
          <template v-if="form.goal.target > 0">
            <label class="field">Wofür <input v-model="form.goal.title" class="input" maxlength="60" required placeholder="Serverkosten im Januar" /></label>
            <label class="field">Bisher eingegangen, in Euro <input v-model.number="form.goal.received" class="input" type="number" min="0" max="1000000" step="1" required @input="form.goal.asOf = ''" /></label>
            <label class="field">Stand vom, leer für heute <input v-model="form.goal.asOf" class="input" type="date" /></label>
          </template>
        </section>

        <section class="box">
          <label class="check"><input v-model="form.open" type="checkbox" /> Seite geöffnet, jeder sieht sie ohne Anmeldung</label>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !changed">Speichern</button></div>
        </section>
      </form>
    </template>
  </section>
</template>

<style scoped>
.parts, .box { display: grid; gap: 12px; }
fieldset { display: grid; gap: 10px; margin: 0; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 6px; font-weight: 600; }
</style>
