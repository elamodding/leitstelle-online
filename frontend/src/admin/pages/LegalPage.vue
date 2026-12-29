<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import FormatField from '@/components/FormatField.vue'
import { adminApi } from '../api'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import { useAdmin } from '../store'
import type { LegalDraft, LegalPreview, LegalState } from '../types'
import { useUnsaved } from '../unsaved'

const admin = useAdmin()
const state = ref<LegalState>()
const busy = ref(false)
const form = reactive<LegalDraft>({
  imprintOpen: false, privacyOpen: false,
  imprint: { name: '', address: '', email: '', contact: '', responsible: '', taxId: '', extra: '' },
  privacy: { own: false, text: '', host: '', mail: '', extra: '' },
})
const original = ref('')
const changed = computed(() => !!state.value && JSON.stringify(form) !== original.value)
useUnsaved(() => changed.value)
const preview = ref<LegalPreview>()
const shown = ref<'imprint' | 'privacy'>('imprint')

function show(fresh: LegalState) {
  state.value = fresh
  preview.value = fresh.preview
  Object.assign(form, structuredClone(fresh.draft))
  original.value = JSON.stringify(form)
}
onMounted(async () => {
  const fresh = await admin.attempt(adminApi.legal)
  if (fresh) show(fresh)
})
async function save() {
  let fresh: LegalState | undefined
  busy.value = true
  const ok = await admin.run('Angaben gespeichert', async () => { fresh = await adminApi.saveLegal(form) })
  busy.value = false
  if (ok && fresh) show(fresh)
}
async function look(page: 'imprint' | 'privacy') {
  shown.value = page
  if (!changed.value) preview.value = state.value?.preview
  else {
    const fresh = await admin.attempt(() => adminApi.previewLegal(form))
    if (fresh) preview.value = fresh
  }
}
/** Der Text des Spiels als Anfang für den eigenen. Schon Geschriebenes bleibt stehen. */
async function ownText() {
  if (form.privacy.text.trim()) return
  const fresh = await admin.attempt(() => adminApi.previewLegal({ ...form, privacy: { ...form.privacy, own: false } }))
  if (fresh && form.privacy.own && !form.privacy.text.trim()) form.privacy.text = fresh.text
}
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /><template v-if="state"><span class="tag" :class="state.draft.imprintOpen ? 'tag-good' : 'tag-bad'">Impressum {{ state.draft.imprintOpen ? 'veröffentlicht' : 'fehlt' }}</span><span class="tag" :class="state.draft.privacyOpen ? 'tag-good' : 'tag-bad'">Datenschutz {{ state.draft.privacyOpen ? 'veröffentlicht' : 'fehlt' }}</span></template></div>
    <template v-if="state">
      <HelpNote>Trag deine Angaben ein, sieh dir die Vorschau an und veröffentliche beide Seiten mit den Haken ganz unten. Danach stehen die Links auf der Anmeldeseite, im Spiel unter „Hilfe“, in den Einstellungen und unten auf Forum, Wiki, News und Spendenseite. Nur der Owner sieht und ändert diese Seite. Im Audit-Log steht, welche Angaben sich geändert haben, nicht ihr Inhalt. Die Texte sind eine Vorlage und keine Rechtsberatung, lass sie vor dem Start prüfen.</HelpNote>
      <p v-if="state.links.imprint || state.links.privacy" class="links">Veröffentlicht: <a v-if="state.links.imprint" :href="state.links.imprint" target="_blank" rel="noopener">{{ state.links.imprint }}</a> <a v-if="state.links.privacy" :href="state.links.privacy" target="_blank" rel="noopener">{{ state.links.privacy }}</a></p>
      <form class="parts" :inert="busy" @submit.prevent="save">
        <section class="box">
          <h2>Wer die Website betreibt</h2>
          <p class="muted">Diese Angaben sieht jeder, der das Impressum öffnet. Suchmaschinen bitten wir, die Seite nicht aufzunehmen.</p>
          <label class="field">Vor- und Nachname <input v-model="form.imprint.name" class="input" maxlength="120" autocomplete="off" /></label>
          <label class="field">Anschrift, an der dir Post zugestellt werden kann <textarea v-model="form.imprint.address" class="input" rows="3" maxlength="500" placeholder="Straße und Hausnummer&#10;PLZ und Ort" /></label>
          <p class="muted">Möchtest du deine private Anschrift nicht nennen, kannst du einen Anbieter für Impressumsadressen nutzen. Er muss Post für dich annehmen dürfen und sie zuverlässig weiterleiten. Schreib seine Anschrift dann mit „c/o“ dazu. Ein Postfach genügt nicht.</p>
          <label class="field">E-Mail-Adresse <input v-model="form.imprint.email" class="input" type="email" maxlength="200" autocomplete="off" /></label>
          <label class="field">Zweiter schneller Kontakt, zum Beispiel eine Telefonnummer <textarea v-model="form.imprint.contact" class="input" rows="2" maxlength="300" /></label>
          <p class="muted">Neben der E-Mail soll es einen weiteren Weg geben, dich schnell zu erreichen. Das kann auch die Adresse eines Kontaktformulars sein. Am besten nimmst du nicht deine private Nummer oder E-Mail-Adresse.</p>
          <label class="field">Verantwortlich für redaktionelle Texte, mit Name und Anschrift <textarea v-model="form.imprint.responsible" class="input" rows="3" maxlength="500" /></label>
          <p class="muted">Nur nötig, wenn deine News wie eine Zeitung über Themen berichten, die für die Öffentlichkeit wichtig sind. Für reine Neuigkeiten zum Spiel bleibt das Feld normalerweise leer.</p>
          <label class="field">Umsatzsteuer-Identifikationsnummer, falls du eine hast <input v-model="form.imprint.taxId" class="input" maxlength="60" placeholder="DE123456789" /></label>
          <FormatField v-model="form.imprint.extra" label="Weitere Angaben im Impressum" :rows="4" :maxlength="10000" />
        </section>

        <section class="box">
          <h2>Datenschutzerklärung</h2>
          <label class="check"><input v-model="form.privacy.own" type="radio" :value="false" /> Das Spiel schreibt den Text und hält ihn aktuell</label>
          <label class="check"><input v-model="form.privacy.own" type="radio" :value="true" @change="ownText" /> Eigener Text</label>
          <template v-if="!form.privacy.own">
            <p class="muted">Der Text nennt, was das Spiel wirklich speichert, wofür und wie lange. Schaltest du einen Dienst ein oder aus, ändert er sich von selbst.</p>
            <p>Zurzeit eingeschaltet: {{ preview?.services.join(', ') || 'keine weiteren Dienste' }}</p>
            <label class="field">Bei wem der Server steht, mit Name und Anschrift <textarea v-model="form.privacy.host" class="input" rows="3" maxlength="500" /></label>
            <label class="field">Wer die E-Mails verschickt, mit Name und Anschrift <textarea v-model="form.privacy.mail" class="input" rows="3" maxlength="500" /></label>
            <p class="muted">Mit beiden brauchst du einen Vertrag zur Auftragsverarbeitung. Die meisten Anbieter bieten ihn im Kundenbereich an.</p>
            <FormatField v-model="form.privacy.extra" label="Eigene Ergänzungen darunter" :rows="6" :maxlength="20000" />
          </template>
          <template v-else>
            <p class="muted">Du beginnst mit dem Text des Spiels und kannst ihn frei ändern. Er passt sich danach nicht mehr an, wenn du einen Dienst einschaltest oder ein Update etwas Neues bringt.</p>
            <FormatField v-model="form.privacy.text" label="Dein Text" :rows="20" :maxlength="60000" />
          </template>
        </section>

        <section class="box">
          <h2>Vorschau</h2>
          <div class="actions">
            <button type="button" class="btn" :aria-pressed="shown === 'imprint'" @click="look('imprint')">Impressum ansehen</button>
            <button type="button" class="btn" :aria-pressed="shown === 'privacy'" @click="look('privacy')">Datenschutzerklärung ansehen</button>
          </div>
          <p v-if="changed" class="muted">Hast du etwas geändert, drücke noch einmal auf den Knopf. Gespeichert wird dabei nichts.</p>
          <iframe v-if="preview" class="preview" sandbox="" :srcdoc="preview[shown]" :title="shown === 'imprint' ? 'Vorschau des Impressums' : 'Vorschau der Datenschutzerklärung'" />
        </section>

        <section class="box">
          <label class="check"><input v-model="form.imprintOpen" type="checkbox" /> Impressum veröffentlichen</label>
          <label class="check"><input v-model="form.privacyOpen" type="checkbox" /> Datenschutzerklärung veröffentlichen</label>
          <p class="muted">Erst mit veröffentlichter Datenschutzerklärung fragt das Spiel die Spieler, ob es technische Daten ihrer Geräte speichern darf. Nutzt du einen eigenen Text, beschreib das dort vorher.</p>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !changed">Speichern</button></div>
        </section>
      </form>
    </template>
  </section>
</template>

<style scoped>
.parts { display: grid; gap: 12px; }
.links { display: flex; flex-wrap: wrap; gap: 4px 14px; overflow-wrap: anywhere; }
.preview { width: 100%; height: 480px; border: 1px solid var(--line); border-radius: var(--radius); background: #0d0d0d; }
[aria-pressed='true'] { border-color: var(--brand-red); }
</style>
