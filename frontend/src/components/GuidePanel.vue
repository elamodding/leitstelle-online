<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import GuidePicture from './GuidePicture.vue'

const emit = defineEmits<{ start: [] }>()
const game = useGame()
const guide = useGuide()
const running = computed(() => game.me?.settings.tutorial)

async function start() {
  await guide.restart()
  emit('start')
  if (![...game.buildings.values()].some((b) => !b.allianceId)) game.dialog = { kind: 'intro' }
}
</script>

<template>
  <div class="guide">
    <section>
      <h3>Einführung</h3>
      <GuidePicture class="picture" name="guide" />
      <p>Die Einführung begleitet dich von der ersten Wache bis zum ersten Einsatz und nennt dir danach immer das nächste Ziel. Der nächste Knopf leuchtet, ein Pfeil zeigt darauf.</p>
      <p v-if="running">Die Einführung läuft gerade. Schließe dieses Fenster und folge dem gelben Pfeil.</p>
      <button v-else class="btn btn-primary" @click="start">Einführung starten</button>
      <button class="btn" @click="game.dialog = { kind: 'intro' }">Bildergeschichte ansehen</button>
    </section>
    <section>
      <h3>Lektionen</h3>
      <p>Kapitel mit Bildern erklären alles: Fahrzeuge kaufen, Wache ausbauen, Personal gewinnen, Lehrgänge, Alarmvorlagen, Notrufe, Funk, Verbund und mehr. Bei vielen führt dich „Zeig es mir“ direkt im Spiel dorthin.</p>
      <button class="btn" @click="game.dialog = { kind: 'tour' }">Lektionen öffnen</button>
    </section>
    <section>
      <h3>Häufige Fragen</h3>
      <details>
        <summary>Warum kommen keine Einsätze?</summary>
        <p>Einsätze entstehen nur, wenn du eine Wache mit passenden Fahrzeugen hast, das Spiel nicht pausiert ist und deine Einsatzliste nicht voll ist. Es kommt nur, was alle deine Fahrzeuge zusammen schaffen: Brauchst du für einen Brand 1.500 Liter Wasser, müssen deine Fahrzeuge so viel mitbringen.</p>
      </details>
      <details>
        <summary>Warum ist ein Einsatz noch nicht fertig, obwohl Fahrzeuge da sind?</summary>
        <p>Im Einsatzfenster steht, was noch fehlt: Fahrzeuge, Personal, Ausrüstung oder Ausbildungen. Die Arbeit beginnt erst, wenn alles vor Ort ist.</p>
      </details>
      <details>
        <summary>Was bedeutet Status 6?</summary>
        <p>Dem Fahrzeug fehlt die ganze Besatzung oder eine vorgeschriebene Fachkraft, zum Beispiel der Notarzt. Unterbesetzt rücken Fahrzeuge trotzdem aus. Wirb in der Wache neue Leute an oder schicke jemanden in einer Schule auf den passenden Lehrgang.</p>
      </details>
      <details>
        <summary>Was ist ein Sprechwunsch?</summary>
        <p>Bei Status 5 fragt ein Fahrzeug nach einem Ziel, zum Beispiel ein Rettungswagen nach dem Krankenhaus. Öffne die Meldung im Funk und wähle ein Ziel. Wenn du es in den Einstellungen so gewählt hast, melden sich Fahrzeuge auch zur Lage. Dann antwortest du mit „Kommen“ und bekommst ihre Schilderung.</p>
      </details>
      <details>
        <summary>Wie baue ich eine Wache aus?</summary>
        <p>In den Details der Wache unter „Ausbau“. Jede Stufe bringt einen Stellplatz, wird aber teurer und dauert länger. Zwei Bauarbeiten laufen je Gebäude gleichzeitig. Die Wartezeit kannst du mit Credits überspringen.</p>
      </details>
      <details>
        <summary>Kann ich ein Gebäude wieder abreißen?</summary>
        <p>Ja, in den Details unter „Übersicht“. In den ersten {{ game.limits.refundHours }} Stunden ist das kostenlos und du bekommst alles zurück. Danach kostet es, je nach Ausbau.</p>
      </details>
      <details>
        <summary>Wie bekomme ich neues Personal?</summary>
        <p>Mit einer Aktion in den Details der Wache. Hauptamtliche Wachen bezahlen Werbung. Eine Freiwillige Feuerwehr oder ein ehrenamtlicher Ortsverband plant Öffentlichkeitsarbeit: Du beschreibst deine Idee, und je sinnvoller sie ist, desto mehr Leute kommen.</p>
      </details>
      <details>
        <summary>Warum rückt mein Fahrzeug nicht sofort aus?</summary>
        <p>Auf hauptamtlichen Wachen dauert es einen Moment, bis die Besatzung im Fahrzeug sitzt. Zu einer Freiwilligen Feuerwehr und einem ehrenamtlichen Ortsverband fahren die Leute erst hin, auf der Karte siehst du sie als kleine Punkte. An manchen Tagen ist Dienst, dann sind schon welche da und es geht schneller. Fahrzeuge, die schon unterwegs sind, fahren immer sofort weiter.</p>
      </details>
      <details>
        <summary>Wo ist mein Fahrzeug auf der Karte geblieben?</summary>
        <p>Die Karte zeigt nur Fahrzeuge, die unterwegs sind. Wer am Einsatzort angekommen ist, steht im Einsatzfenster.</p>
      </details>
      <details>
        <summary>Welche Organisationen kann ich wann bauen?</summary>
        <p>Mit Feuerwehr, Landespolizei, THW und Rettungsdienst kannst du sofort anfangen. Beim ersten THW-Ortsverband wählst du einen Fachbereich, der gleich dabei ist. Ortsverband des Rettungsdienstes, Wasser-, Berg- und Seenotrettung kommen später dazu: Wie viele eigene Gebäude du vorher brauchst, steht im Baufenster. Die Wasserrettung braucht ein Gewässer in der Nähe, die Bergrettung Berge oder Felsen, die Seenotrettung die Küste.</p>
      </details>
      <details>
        <summary>Wie funktionieren Folgeeinsätze?</summary>
        <p>Im Reiter „Weiteralarmieren“ merkst du ein beschäftigtes Fahrzeug für bis zu {{ game.limits.followUps }} weitere Einsätze vor. Es fährt sie der Reihe nach an. Warten zwei Einsätze gegenseitig auf ihre Fahrzeuge, kommt keiner voran: Ziehe dann eines sofort ab oder schicke ein weiteres.</p>
      </details>
      <details>
        <summary>Was sind AGT?</summary>
        <p>Atemschutzgeräteträger. Bei Bränden müssen genug davon vor Ort sein. Das Personal einer neuen Feuerwache hat die Ausbildung, angeworbene Kräfte brauchen erst den Lehrgang in der Feuerwehrschule. Wie viele dabei sind, meldet eine Freiwillige Feuerwehr auf der Anfahrt über Funk.</p>
      </details>
      <details>
        <summary>Warum meldet sich ein Fahrzeug „nicht ausrückefähig“?</summary>
        <p>Auf einer ehrenamtlichen Wache kommt bei jedem Alarm nur ein zufälliger Teil der Leute. Zum Ausrücken müssen bei der Feuerwehr mindestens {{ game.limits.minBreathing }} AGT dabei sein, bei Spezialfahrzeugen auch die nötigen Fachkräfte. Sonst bleibt das Fahrzeug auf der Wache und steht {{ game.limits.pauseMinutes }} Minuten auf Status 6. Alarmiere dann ein anderes. Mit mehr Leuten und mehr AGT-Lehrgängen passiert das seltener.</p>
      </details>
      <details>
        <summary>Wozu ist die Pumpenleistung gut?</summary>
        <p>Vollgelaufene Keller, Baugruben und Hochwasser musst du abpumpen. Im Einsatzfenster steht, wie viele Liter pro Minute nötig sind. Alle Fahrzeuge vor Ort pumpen zusammen. Mit mehr Leistung als nötig geht es schneller, höchstens {{ game.limits.pumpMaxFactor.toLocaleString('de-DE') }}-mal.</p>
      </details>
      <details>
        <summary>Wie fahre ich auf der Karte mit einem Fahrzeug mit?</summary>
        <p>Klicke ein fahrendes Fahrzeug an und wähle „Verfolgen“. Aus der Nähe hörst du bei Blaulichtfahrten das Horn. Rettungswagen und NEF schalten an Kreuzungen vom E-Horn aufs Presslufthorn um, beim THW wählst du das Horn beim Kauf oder später im Fahrzeugfenster. Der Ton-Schalter oben schaltet es ab. Verschiebst du die Karte, endet das Verfolgen.</p>
      </details>
      <details>
        <summary>Wie funktionieren Booster?</summary>
        <p>Unter „Belohnungen“ → „Boni“ holst du jeden Tag eine Belohnung ab, am siebten Tag in Folge mit einem zufälligen Booster. Alle Booster sammeln sich dort unter „Booster“ und verfallen nicht. Dort löst du sie ein, wann du willst. Verbandsbooster wirken für alle Mitglieder deines Verbunds.</p>
      </details>
      <details>
        <summary>Was machen Disponenten?</summary>
        <p>In jeder Leitstelle stellst du bis zu {{ game.limits.dispatchers }} Disponenten ein. Du kannst beliebig viele Leitstellen bauen, je mehr davon besetzt sind, desto schneller folgt der nächste Einsatz. Nach ihrer Ausbildung übernimmt jeder bis zu {{ game.limits.dispatchPerDay }} Einsätze am Tag, wenn du nicht im Spiel bist und deine freien Fahrzeuge alles abdecken. Dafür gibt es anfangs {{ Math.round(game.limits.dispatchCredits * 100) }} % der Credits, mit Erfahrung, Fachlehrgängen und Erweiterungen mehr. Unter „Übersicht“ → „Leitstellen“ legst du fest, was sie übernehmen und ob sie auch helfen, während du spielst. Gehalt bekommen sie wie hauptamtliche Kräfte.</p>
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
section > .picture { max-width: 420px; }
details { width: 100%; padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
summary { cursor: pointer; font-weight: 600; }
details p { margin-top: 6px; }
ul { margin: 0; padding-left: 20px; display: grid; gap: 4px; }
</style>
