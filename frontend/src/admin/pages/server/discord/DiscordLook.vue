<script setup lang="ts">
import { computed } from 'vue'
import type { DiscordOptions } from '../../../types'
import { useAdmin } from '../../../store'
import DiscordArt from './DiscordArt.vue'

/** Erscheinungsbild und allgemeine Einstellungen des Servers und des Bots. */
const form = defineModel<DiscordOptions>({ required: true })
const admin = useAdmin()
const traits = computed({
  get: () => form.value.look.traits.join('\n'),
  set: text => { form.value.look.traits = text.split('\n').slice(0, 5) },
})
async function copy(text: string) {
  const done = await navigator.clipboard?.writeText(text).then(() => true, () => false) ?? false
  admin.notify(done ? 'Kopiert' : 'Der Browser erlaubt das Kopieren nicht')
}
const LEVELS = { NONE: 'Keine', LOW: 'E-Mail bestätigt', MEDIUM: 'Seit 5 Minuten bei Discord', HIGH: 'Seit 10 Minuten auf dem Server', VERY_HIGH: 'Telefonnummer bestätigt' }
const FILTERS = { OFF: 'Aus', NO_ROLE: 'Bilder von Mitgliedern ohne Rolle prüfen', ALL: 'Alle Bilder prüfen' }
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Server</h2>
      <label class="check"><input v-model="form.look.on" type="checkbox" /> Der Bot stellt Aussehen und Einstellungen des Servers ein</label>
      <fieldset :disabled="!form.look.on">
        <label class="field">Name, leer lässt ihn, wie er ist <input v-model="form.look.name" class="input" maxlength="100" /></label>
        <label class="field">Beschreibung <textarea v-model="form.look.description" class="input" rows="3" maxlength="300" /></label>
        <p class="muted">Ist sie in Discord noch leer, trägt der Bot sie von selbst ein. Nimmt Discord sie nicht an, schalte in den Servereinstellungen die Community-Funktion ein.</p>
        <label class="field">Servereigenschaften, je Zeile ein Emoji und ein kurzer Text, höchstens fünf <textarea v-model="traits" class="input" rows="5" /></label>
        <ul class="traits">
          <li v-for="(line, i) in form.look.traits.filter(t => t.trim())" :key="i"><span>{{ line }}</span><button type="button" class="btn" @click="copy(line)">Kopieren</button></li>
        </ul>
        <p class="muted">Der Bot versucht, sie ins Serverprofil einzutragen. Ob Discord das einem Bot erlaubt, steht unter „Emojis, Sticker und Profil“. Wenn nicht, kopierst du sie hier und fügst sie in den Servereinstellungen unter „Serverprofil“ ein.</p>
        <label class="check"><input v-model="form.look.icon" type="checkbox" /> Bild des Spiels für Server und Bot</label>
        <label class="check"><input v-model="form.look.banner" type="checkbox" /> Banner und Bild hinter der Einladung, sobald der Server genug Boosts hat</label>
        <label class="field">Wer schreiben darf
          <select v-model="form.look.verification" class="input"><option v-for="(label, key) in LEVELS" :key="key" :value="key">{{ label }}</option></select>
        </label>
        <label class="field">Benachrichtigungen neuer Mitglieder
          <select v-model="form.look.notifications" class="input"><option value="MENTIONS_ONLY">Nur bei Erwähnungen</option><option value="ALL_MESSAGES">Bei jeder Nachricht</option></select>
        </label>
        <label class="field">Filter für anstößige Bilder
          <select v-model="form.look.filter" class="input"><option v-for="(label, key) in FILTERS" :key="key" :value="key">{{ label }}</option></select>
        </label>
        <label class="field">Abwesende in einen eigenen Sprachkanal
          <select v-model.number="form.look.afkMinutes" class="input"><option :value="0">Nie</option><option v-for="m in [1, 5, 15, 30, 60]" :key="m" :value="m">Nach {{ m }} Minuten</option></select>
        </label>
      </fieldset>
    </section>
    <DiscordArt v-model="form" />
    <section class="box">
      <h2>Bot und Nachrichten</h2>
      <label class="field">Name des Bots auf dem Server <input v-model="form.look.botName" class="input" maxlength="32" /></label>
      <label class="field">Text im Profil des Bots <textarea v-model="form.look.botText" class="input" rows="3" maxlength="400" /></label>
      <label class="field">Status, steht hinter „Hört“ <input v-model="form.look.activity" class="input" maxlength="100" /></label>
      <label class="field">Adresse des Spiels für Knöpfe, leer = Domain des Servers <input v-model.trim="form.gameUrl" class="input" maxlength="200" placeholder="https://spiel.example.de" /></label>
      <p class="muted">Mit ihr steht unter jeder Verbandswerbung ein Knopf, der direkt auf die Beitrittsseite des Verbunds führt. Frühere Werbung bekommt ihn nachträglich.</p>
      <label class="field">Farbe der Nachrichten <input v-model="form.color" class="input color" type="color" /></label>
      <label class="check"><input v-model="form.images" type="checkbox" /> Titelbilder über Willkommen, Regeln, Rollen, Tickets und Verknüpfen</label>
    </section>
  </div>
  <p class="muted">Status und Farbe gelten sofort, fehlende Emojis, Sticker und leere Felder im Profil ergänzt der Bot jede Stunde, alles andere gilt nach „Gestaltung und Rechte anwenden“ unter „Bot und Aufbau“. Was Discord nicht zulässt, steht dort im Ablauf mit dem Grund.</p>
</template>

<style scoped>
fieldset { display: grid; gap: 14px; border: 0; margin: 0; padding: 0; min-width: 0; }
fieldset:disabled { opacity: 0.6; }
.traits { display: grid; gap: 6px; list-style: none; margin: 0; padding: 0; }
.traits li { align-items: center; display: flex; gap: 10px; justify-content: space-between; }
.color { width: 4rem; padding: 2px; }
</style>
