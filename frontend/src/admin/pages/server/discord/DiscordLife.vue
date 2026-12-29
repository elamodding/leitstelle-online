<script setup lang="ts">
import { computed } from 'vue'
import { LINES } from '../../../discord'
import type { DiscordOptions } from '../../../types'

/** Alles, was den Server von selbst lebendig hält. Jede Funktion lässt sich einzeln abschalten. */
const form = defineModel<DiscordOptions>({ required: true })
const life = computed(() => form.value.life)
const list = (read: () => string[], write: (lines: string[]) => void) => computed({ get: () => LINES.text(read()), set: (text) => write(LINES.list(text)) })
const steps = list(() => life.value.levels.roles, (lines) => { life.value.levels.roles = lines })
const questions = list(() => life.value.quiz.questions, (lines) => { life.value.quiz.questions = lines })
const alarms = list(() => life.value.alarm.texts, (lines) => { life.value.alarm.texts = lines })
const links = list(() => life.value.sites.more, (lines) => { life.value.sites.more = lines })
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Eigene Sprachkanäle</h2>
      <label class="check"><input v-model="life.rooms.on" type="checkbox" /> Wer „➕ Kanal öffnen“ betritt, bekommt einen eigenen Kanal</label>
      <p class="muted">Sind alle weg, verschwindet er. Umbenennen, Plätze festlegen, schließen und übernehmen geht über Knöpfe im Chat des Kanals.</p>
      <label class="field">Name, {name} ist das Mitglied <input v-model="life.rooms.name" class="input" maxlength="60" required /></label>
      <label class="field">Plätze zu Beginn, 0 = beliebig viele <input v-model.number="life.rooms.size" class="input" type="number" min="0" max="99" required /></label>
      <label class="field">Höchstens zur selben Zeit <input v-model.number="life.rooms.max" class="input" type="number" min="1" max="50" required /></label>
    </section>

    <section class="box">
      <h2>Stufen</h2>
      <label class="check"><input v-model="life.levels.on" type="checkbox" /> Punkte für Nachrichten und Gespräche, /level und /bestenliste</label>
      <label class="field">Punkte je Nachricht <input v-model.number="life.levels.message" class="input" type="number" min="0" max="100" required /></label>
      <label class="field">Sekunden, bis die nächste Nachricht zählt <input v-model.number="life.levels.pause" class="input" type="number" min="0" max="3600" required /></label>
      <label class="field">Punkte je Minute im Gespräch, 0 = keine <input v-model.number="life.levels.voice" class="input" type="number" min="0" max="100" required /></label>
      <p class="muted">Allein, stumm oder im Kanal für Abwesende gibt es nichts. Stufe 1 beginnt bei 100 Punkten, Stufe 5 bei 1.500, Stufe 10 bei 5.500.</p>
      <label class="field">Credits im Spiel je Stufe, 0 = keine <input v-model.number="life.levels.credits" class="input" type="number" min="0" max="1000000" required /></label>
      <p class="muted">Credits bekommt nur, wer sein Spielkonto verknüpft hat, jede Stufe einmal.</p>
      <label class="check"><input v-model="life.levels.announce" type="checkbox" /> Aufstiege in der „ruhmeshalle“ melden</label>
      <label class="field">Rollen, je Zeile Stufe, Name und Farbe <textarea v-model.lazy="steps" class="input" rows="7" placeholder="10 🎖️ Stammbesetzung #FB8C00" /></label>
      <p class="muted">Jeder trägt die Rolle der höchsten erreichten Stufe. Der Bot legt sie an, ändert und löscht sie von selbst.</p>
    </section>

    <section class="box">
      <h2>Tagesquiz</h2>
      <label class="check"><input v-model="life.quiz.on" type="checkbox" /> Jeden Tag eine Frage im Kanal „quiz“</label>
      <label class="check"><input v-model="life.quiz.ai" type="checkbox" /> Die KI schreibt jeden Tag eine neue Frage</label>
      <p class="muted">Jeden Tag eine Frage, die es noch nicht gab. Dafür braucht es einen Schlüssel unter „KI“. Ohne ihn oder wenn die KI nicht antwortet, kommt die Frage aus der Liste.</p>
      <label class="field">Ab … Uhr <input v-model.number="life.quiz.hour" class="input" type="number" min="0" max="23" required /></label>
      <label class="field">Punkte für die richtige Antwort <input v-model.number="life.quiz.points" class="input" type="number" min="0" max="10000" required /></label>
      <label class="field">Credits für Verknüpfte, 0 = keine <input v-model.number="life.quiz.credits" class="input" type="number" min="0" max="1000000" required /></label>
      <label class="field">Fragen, je Zeile: Frage | richtige Antwort | falsche | falsche <textarea v-model.lazy="questions" class="input" rows="12" /></label>
      <p class="muted">Zurzeit {{ life.quiz.questions.length }} Fragen. Die richtige Antwort steht immer zuerst, der Bot mischt sie. Erst wenn aus der Liste alle dran waren, wiederholt er sich.</p>
    </section>

    <section class="box">
      <h2>Blitzalarm</h2>
      <label class="check"><input v-model="life.alarm.on" type="checkbox" /> Ab und zu ein Einsatz im Chat, wer zuerst drückt, übernimmt</label>
      <p class="muted">Kommt nur zwischen 9 und 22 Uhr und nur dort, wo gerade jemand schreibt.</p>
      <label class="field">Höchstens am Tag <input v-model.number="life.alarm.perDay" class="input" type="number" min="1" max="24" required /></label>
      <label class="field">Punkte <input v-model.number="life.alarm.points" class="input" type="number" min="0" max="10000" required /></label>
      <label class="field">Meldungen, eine je Zeile <textarea v-model.lazy="alarms" class="input" rows="8" /></label>
    </section>

    <section class="box">
      <h2>Alle Links zum Spiel</h2>
      <label class="check"><input v-model="life.sites.on" type="checkbox" /> Kanal „alle-links“ im Bereich „Leitstelle“ mit Beschreibung und Knopf zu jeder Seite</label>
      <p class="muted">Spiel, News, Forum, Wiki, Spendenseite, TikTok und Instagram trägt der Bot selbst ein. Eine Seite steht dort, solange sie auch im Spiel verlinkt ist. Den Kanal legt der Bot von selbst an, Änderungen erscheinen nach etwa einer Minute.</p>
      <label class="field">Weitere Links, je Zeile: Name | Adresse | Beschreibung <textarea v-model.lazy="links" class="input" rows="4" placeholder="📸 Instagram | https://www.instagram.com/name | Bilder und Storys" /></label>
      <p class="muted">Höchstens 10. Die Beschreibung darf fehlen. Schaltest du ab, bleibt der Kanal stehen, bis du ihn in Discord löschst. Danach bleibt er weg, bis du unter „Bot und Aufbau“ „Nur ergänzen“ startest.</p>
    </section>

    <section class="box">
      <h2>Außerdem</h2>
      <label class="check"><input v-model="life.weekly" type="checkbox" /> Montags um 10 Uhr die Besten der Woche ehren</label>
      <label class="check"><input v-model="life.counters" type="checkbox" /> Ganz oben in der Kanalliste: Adresse des Spiels, Spieler online, offene Einsätze und Mitglieder</label>
      <label class="check"><input v-model="life.suggestions" type="checkbox" /> Unter Vorschläge kommen 👍, 👎 und ein Thema zum Besprechen</label>
      <p class="muted">Gilt für jeden Kanal, in dessen Namen „vorschl“ steht.</p>
      <label class="check"><input v-model="life.creators" type="checkbox" /> Kanal „creator“: alle aktiven Creator-Codes mit der Zahl ihrer Spieler, alle 10 Minuten aktuell</label>
      <label class="check"><input v-model="life.polls" type="checkbox" /> Das Team startet mit /umfrage Umfragen</label>
      <p class="muted">Neue Kanäle dafür legt „Bot und Aufbau“ mit „Nur ergänzen“ an. Schaltest du etwas ab, bleibt sein Kanal stehen, bis du ihn in Discord löschst.</p>
    </section>
  </div>
</template>
