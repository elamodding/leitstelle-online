<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'

const emit = defineEmits<{ start: [] }>()
const game = useGame()
const running = computed(() => game.me?.settings.tutorial)

async function start() {
  await game.setTutorial(true)
  emit('start')
}
</script>

<template>
  <div class="guide">
    <section>
      <h3>Einführung</h3>
      <p>Drei Schritte zeigen dir das Wichtigste: Feuerwache bauen, Fahrzeug kaufen, ersten Einsatz abarbeiten.</p>
      <p v-if="running">Die Einführung läuft gerade. Die Hinweise stehen oben im Spiel.</p>
      <button v-else class="btn btn-primary" @click="start">Einführung starten</button>
    </section>
    <section>
      <h3>Häufige Fragen</h3>
      <details>
        <summary>Warum kommen keine Einsätze?</summary>
        <p>Einsätze entstehen nur, wenn du eine Wache mit passenden Fahrzeugen hast, das Spiel nicht pausiert ist und deine Einsatzliste nicht voll ist.</p>
      </details>
      <details>
        <summary>Warum ist ein Einsatz noch nicht fertig, obwohl Fahrzeuge da sind?</summary>
        <p>Im Einsatzfenster steht, was noch fehlt: Fahrzeuge, Personal, Ausrüstung oder Ausbildungen. Die Arbeit beginnt erst, wenn alles vor Ort ist.</p>
      </details>
      <details>
        <summary>Was bedeutet Status 6?</summary>
        <p>Dem Fahrzeug fehlt Personal oder eine Ausbildung. Stelle in der Wache Personal ein oder schicke Leute in einer Schule auf den passenden Lehrgang.</p>
      </details>
      <details>
        <summary>Was ist ein Sprechwunsch?</summary>
        <p>Bei Status 5 fragt ein Fahrzeug nach einem Ziel, zum Beispiel ein Rettungswagen nach dem Krankenhaus. Öffne die Meldung im Funk und wähle ein Ziel.</p>
      </details>
      <details>
        <summary>Wann kann ich Katastrophenschutz, Wasser-, Berg- und Seenotrettung bauen?</summary>
        <p>Wie viele eigene Gebäude du vorher brauchst, steht im Baumenü. Die Wasserrettung braucht ein Gewässer in der Nähe, die Bergrettung Berge oder Felsen, die Seenotrettung die Küste.</p>
      </details>
      <details>
        <summary>Warum fliegt der Hubschrauber geradeaus?</summary>
        <p>Nur Luftfahrzeuge nehmen den direkten Weg. Alle anderen Fahrzeuge fahren auf echten Straßen, auch die Boote auf ihren Anhängern bis zum Ufer. Der Rettungshubschrauber zählt auch als Rettungswagen und Notarzt.</p>
      </details>
    </section>
    <section>
      <h3>Regeln</h3>
      <ul>
        <li>Gehe im Chat und in Namen respektvoll mit anderen um.</li>
        <li>Beleidigungen, Werbung und persönliche Daten anderer sind verboten.</li>
        <li>Spiele nur mit einem Konto und ohne Programme, die für dich klicken.</li>
        <li>Verstöße kannst du melden. Das Team kann Konten stummschalten oder sperren.</li>
      </ul>
    </section>
  </div>
</template>

<style scoped>
.guide { display: grid; gap: 18px; padding: 14px; }
section { display: grid; gap: 8px; justify-items: start; }
h3 { font-size: 16px; }
details { width: 100%; padding: 8px 10px; background: var(--surface-2); border-radius: 4px; }
summary { cursor: pointer; font-weight: 600; }
details p { margin-top: 6px; }
ul { margin: 0; padding-left: 20px; display: grid; gap: 4px; }
</style>
