<script setup lang="ts">
import type { DiscordOptions } from '../../../types'

/** Verknüpfung mit dem Spielkonto und Begrüßung neuer Mitglieder. */
const form = defineModel<DiscordOptions>({ required: true })
defineProps<{ members: boolean }>()
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Spielkonto verknüpfen</h2>
      <label class="check"><input v-model="form.link.on" type="checkbox" /> Spieler dürfen ihr Discord-Konto verknüpfen</label>
      <p class="muted">Den Code dafür holen sie sich in den Einstellungen des Spiels. Danach bekommen sie die Rolle ihrer Stufe.</p>
      <label class="check"><input v-model="form.link.required" type="checkbox" :disabled="!form.link.on" /> Verknüpfung ist Pflicht, ohne sie geht es nicht ins Spiel</label>
      <p class="muted">Gilt für alle Spieler, auch für bestehende und für das Team im Spiel. Der Admin-Bereich bleibt immer erreichbar. Die Pflicht ruht, solange der Bot nicht verbunden ist oder die Einladung zum Server fehlt, damit niemand ausgesperrt wird.</p>
      <label class="check"><input v-model="form.link.mirror" type="checkbox" /> Tickets aus dem Spiel auch auf Discord führen</label>
      <p class="muted">Schaltest du das ab, löscht der Bot die Kanäle dazu. Im Spiel bleiben die Tickets mit ihrem Verlauf.</p>
      <p class="muted">Jedes Ticket bekommt einen Kanal für das Team. Wer verknüpft ist, sieht dort auch das eigene. Nachrichten erscheinen auf beiden Seiten, interne Notizen nur im Admin-Bereich.</p>
      <label class="field">Text im Kanal „konto-verknüpfen“ <textarea v-model="form.link.text" class="input" rows="9" maxlength="2000" required /></label>
    </section>
    <section class="box">
      <h2>Begrüßung</h2>
      <p v-if="!members" class="box">Dafür fehlt dem Bot der „Server Members Intent“. Schalte ihn im Entwicklerportal unter „Bot“ ein und verbinde neu.</p>
      <label class="check"><input v-model="form.join.on" type="checkbox" /> Neue Mitglieder im Kanal „neu-dabei“ begrüßen</label>
      <label class="field">Begrüßung <textarea v-model="form.join.text" class="input" rows="6" maxlength="2000" required /></label>
      <label class="check"><input v-model="form.join.dm" type="checkbox" /> Neuen Mitgliedern eine Direktnachricht schicken</label>
      <label class="field">Direktnachricht <textarea v-model="form.join.dmText" class="input" rows="4" maxlength="1500" required /></label>
      <label class="check"><input v-model="form.join.leave" type="checkbox" /> Auch melden, wer den Server verlässt</label>
      <label class="field">Abschied <input v-model="form.join.leaveText" class="input" maxlength="500" required /></label>
      <p class="muted">Der Bot ersetzt {name}, {mention}, {server} und {anzahl}.</p>
    </section>
  </div>
  <p class="muted">Gespeichertes gilt sofort. Nur neue Kanäle und der Text im Kanal brauchen „Nur ergänzen“ unter „Bot und Aufbau“.</p>
</template>
