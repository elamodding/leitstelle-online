<script setup lang="ts">
import type { DiscordOptions } from '../../../types'

/** Kanäle, Themen für Tickets und die Texte des Bots. */
const form = defineModel<DiscordOptions>({ required: true })
const TEXTS = [
  { key: 'welcome', label: 'Willkommen', max: 2000 }, { key: 'rules', label: 'Regeln', max: 2000 },
  { key: 'roleText', label: 'Über den Rollen zur Wahl', max: 2000 },
  { key: 'ticketIntro', label: 'Über den Knöpfen für Tickets', max: 2000 },
  { key: 'ticketReply', label: 'Begrüßung im neuen Ticket', max: 1500 },
] as const
const MAX_TOPICS = 10
</script>

<template>
  <div class="boxes">
    <section class="box wide">
      <h2>Kanäle</h2>
      <label class="field">Bereiche und Kanäle <textarea v-model="form.layout" class="input code" rows="18" maxlength="20000" spellcheck="false" /></label>
      <p class="muted">„# Name“ beginnt einen Bereich, „name: Thema“ ist ein Textkanal, „+ Name“ ein Sprachkanal. Mit „(lesen)“ hinter dem Namen schreibt dort nur das Team, mit „(team)“ sieht ihn auch nur das Team. Das geht bei Bereichen und bei einzelnen Kanälen. Die Kanäle für Regeln, Ankündigungen, Verknüpfen und Tickets legt der Bot immer selbst an.</p>
      <label class="field">Muster für die Namen der Bereiche <input v-model="form.categoryStyle" class="input" maxlength="40" required /></label>
      <p class="muted">{name} steht für den Namen. Ein Bereich „💡 Hilfe“ heißt so: {{ form.categoryStyle.replace('{name}', '💡 Hilfe') }}</p>
    </section>
    <section class="box">
      <h2>Bereiche der Verbünde</h2>
      <label class="check"><input v-model="form.alliances.on" type="checkbox" /> Jeder Verbund bekommt einen eigenen Bereich und eine eigene Rolle</label>
      <p class="muted">Nur seine verknüpften Mitglieder sehen ihn. Regeln, Mitteilungen, Mitglieder, Kasse, Gebäude, Einsätze und Bewerbungen stehen dort wie im Spiel, der Chat läuft in beide Richtungen.</p>
      <label class="check"><input v-model="form.alliances.atOnce" type="checkbox" /> Sofort anlegen, sobald es den Verbund gibt, auch wenn noch niemand sein Konto verknüpft hat</label>
      <label v-if="!form.alliances.atOnce" class="field">Ab so vielen verknüpften Mitgliedern auf dem Server <input v-model.number="form.alliances.minMembers" class="input" type="number" min="1" max="50" required /></label>
      <label class="field">Höchstens so viele Bereiche <input v-model.number="form.alliances.max" class="input" type="number" min="1" max="55" required /></label>
      <p class="muted">Discord erlaubt 500 Kanäle und 250 Rollen je Server. Ein Bereich braucht acht Kanäle und eine Rolle. Ist kein Platz mehr, warten die übrigen Verbünde, zuerst kommen die mit den meisten verknüpften Mitgliedern. Bereiche, die niemand sieht, machen dann Platz. Warum ein Verbund noch keinen hat, steht unter „Überblick“.</p>
      <p class="muted">Löst sich ein Verbund auf, verschwindet sein Bereich. <template v-if="!form.alliances.atOnce">Ohne verknüpftes Mitglied verschwindet er nach sieben Tagen. </template> Schaltest du alles ab, löscht der Bot die Bereiche samt Nachrichten.</p>
    </section>
    <section class="box">
      <h2>Tickets und Meldungen</h2>
      <label class="check"><input v-model="form.news" type="checkbox" /> Neuigkeiten des Spiels in „ankündigungen“ übernehmen</label>
      <label class="check"><input v-model="form.releases" type="checkbox" /> Neue Versionen in „updates“ melden</label>
      <label class="check"><input v-model="form.events" type="checkbox" /> Beginn und Ende von Events in „events“ melden</label>
      <label class="check"><input v-model="form.globals" type="checkbox" /> Globale Großschadenslagen in „großschadenslagen“ melden</label>
      <label class="check"><input v-model="form.ads" type="checkbox" /> Verbünde dürfen im Kanal „verbandswerbung“ werben</label>
      <label class="check"><input v-model="form.signups" type="checkbox" /> Neue Registrierungen in „registrierungen“ melden, nur für das Team sichtbar</label>
      <label class="check"><input v-model="form.feedback" type="checkbox" /> Antworten auf Feedback-Fragen in Pop-ups in „feedback“ schreiben, nur für das Team sichtbar</label>
      <label class="check"><input v-model="form.moderation" type="checkbox" /> Neues zum Prüfen (Grafikpacks, Meldungen) in „moderation“ melden, erwähnt die Moderatoren</label>
      <label class="check"><input v-model="form.team" type="checkbox" /> Bereich „Teamzentrale“ nur für das Team: Übersicht, Ankündigungen, Aufgaben, Bewerbungen, Abwesenheiten und vier Sprachkanäle</label>
      <p class="muted">Eigene Kanäle dafür legt „Bot und Aufbau“ mit „Nur ergänzen“ an. Bis dahin stehen Events und Großschadenslagen bei den Ankündigungen, Werbung und Registrierungen gibt es erst mit eigenem Kanal. Preis und Anzahl der Werbung stehen unter Einstellungen, „Verbünde“.</p>
      <label class="check"><input v-model="form.tickets" type="checkbox" /> Tickets auf Discord annehmen</label>
      <label class="field">Offene Tickets je Mitglied <input v-model.number="form.maxOpen" class="input" type="number" min="1" max="10" required /></label>
      <h3>Themen für Tickets</h3>
      <div v-for="(topic, i) in form.topics" :key="i" class="topic">
        <label class="field">Thema <input v-model="topic.label" class="input" maxlength="40" required /></label>
        <label class="field">Frage dazu <input v-model="topic.hint" class="input" maxlength="100" /></label>
        <button type="button" class="btn btn-small" :disabled="form.topics.length === 1" :aria-label="`Thema ${topic.label} entfernen`" @click="form.topics.splice(i, 1)">Entfernen</button>
      </div>
      <div class="actions"><button type="button" class="btn btn-small" :disabled="form.topics.length >= MAX_TOPICS" @click="form.topics.push({ label: '', hint: '' })">Thema hinzufügen</button></div>
    </section>
    <section class="box">
      <h2>Texte</h2>
      <label v-for="t in TEXTS" :key="t.key" class="field">{{ t.label }} <textarea v-model="form[t.key]" class="input" rows="6" :maxlength="t.max" required /></label>
      <p class="muted">Der Bot schreibt alle Texte als farbige Karten. „# Titel“ in der ersten Zeile wird zur Überschrift, „### Abschnitt“ gliedert, **Text** ist fett.</p>
    </section>
  </div>
  <p class="muted">Texte, Themen und Kanäle kommen erst über „Bot und Aufbau“ in Discord an.</p>
</template>

<style scoped>
.wide { grid-column: 1 / -1; }
.topic { display: grid; grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr)); gap: 0.5rem; align-items: end; margin-bottom: 0.75rem; }
.code { font-family: ui-monospace, monospace; }
</style>
