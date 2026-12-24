<script setup lang="ts">
import { computed } from 'vue'
import { LINES } from '../../../discord'
import type { DiscordOptions } from '../../../types'

/** Automatische Moderation. */
const form = defineModel<DiscordOptions>({ required: true })
defineProps<{ content: boolean }>()
const words = computed({ get: () => LINES.text(form.value.guard.words), set: (text) => { form.value.guard.words = LINES.list(text) } })
const domains = computed({
  get: () => LINES.text(form.value.guard.domains),
  set: (text) => { form.value.guard.domains = LINES.list(text).map((d) => d.toLowerCase().replace(/^https?:\/\//, '').replace(/^www\./, '').replace(/\/.*$/, '')) },
})
</script>

<template>
  <p v-if="!content" class="box">Der Bot darf keine Texte lesen, deshalb greift hier nichts. Schalte im Entwicklerportal unter „Bot“ den „Message Content Intent“ ein und verbinde neu.</p>
  <label class="check"><input v-model="form.guard.on" type="checkbox" /> Automatische Moderation einschalten</label>
  <p class="muted">Bei einem Verstoß löscht der Bot die Nachricht, nennt kurz den Grund und schreibt ins Protokoll. Das Team und Tickets sind ausgenommen. Eine 0 schaltet die jeweilige Zahl ab.</p>
  <div class="boxes">
    <section class="box">
      <h2>Spam</h2>
      <div class="fields">
        <label class="field">Nachrichten <input v-model.number="form.guard.messages" class="input" type="number" min="0" max="50" required /></label>
        <label class="field">in Sekunden <input v-model.number="form.guard.seconds" class="input" type="number" min="1" max="60" required /></label>
        <label class="field">Derselbe Text in 2 Minuten <input v-model.number="form.guard.repeats" class="input" type="number" min="0" max="20" required /></label>
        <label class="field">Erwähnungen je Nachricht <input v-model.number="form.guard.mentions" class="input" type="number" min="0" max="50" required /></label>
        <label class="field">Großbuchstaben (%) <input v-model.number="form.guard.caps" class="input" type="number" min="0" max="100" required /></label>
      </div>
    </section>
    <section class="box">
      <h2>Folgen</h2>
      <div class="fields">
        <label class="field">Verstöße in 24 Stunden <input v-model.number="form.guard.strikes" class="input" type="number" min="0" max="20" required /></label>
        <label class="field">danach Pause (Minuten) <input v-model.number="form.guard.timeoutMinutes" class="input" type="number" min="1" max="40320" required /></label>
      </div>
      <p class="muted">Während der Pause kann das Mitglied weder schreiben noch sprechen.</p>
    </section>
    <section class="box">
      <h2>Links</h2>
      <label class="check"><input v-model="form.guard.invites" type="checkbox" /> Einladungen zu anderen Servern löschen</label>
      <label class="check"><input v-model="form.guard.links" type="checkbox" /> Nur Links auf diese Seiten erlauben</label>
      <label class="field">Erlaubte Seiten, eine je Zeile <textarea v-model.lazy="domains" class="input" rows="6" placeholder="youtube.com" /></label>
    </section>
    <section class="box">
      <h2>Wörter</h2>
      <label class="check"><input v-model="form.guard.gameWords" type="checkbox" /> Wortfilter des Spiels auch hier anwenden</label>
      <label class="field">Weitere gesperrte Wörter, eines je Zeile <textarea v-model.lazy="words" class="input" rows="6" /></label>
      <p class="muted">Ein Stern am Anfang oder Ende trifft auch Teile von Wörtern, zum Beispiel „spam*“.</p>
    </section>
  </div>
  <p class="muted">Gespeichertes gilt sofort. Dem Team helfen dazu die Befehle /verwarnen, /verwarnungen, /stumm und /aufraeumen.</p>
</template>
