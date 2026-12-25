<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import type { PictureName } from '@/lib/pictures'
import BaseDialog from './BaseDialog.vue'
import GuidePicture from './GuidePicture.vue'

/** Bildergeschichte für alle, die so ein Spiel noch nie gespielt haben. */
const PAGES: { title: string; text: string; picture: PictureName }[] = [
  { title: 'Worum geht es?', picture: 'loop', text: 'Du leitest eine Leitstelle. Menschen brauchen Hilfe, und du schickst Feuerwehr, Rettungsdienst, Polizei oder THW los. Für jeden geschafften Einsatz bekommst du Credits, das Geld im Spiel. Damit baust du immer weiter aus.' },
  { title: 'Alles beginnt mit einer Wache', picture: 'station', text: 'Du suchst auf einer echten Karte einen Ort aus, zum Beispiel deine Heimat. Dort baust du deine erste Wache. Einsätze entstehen in ihrem Umkreis.' },
  { title: 'Die Wache braucht Fahrzeuge und Leute', picture: 'vehicle', text: 'Jedes Fahrzeug steht auf einem Stellplatz und braucht eine Besatzung. Welche Fahrzeuge du hast, bestimmt, welche Einsätze kommen. Du bekommst also nur, was du auch schaffen kannst.' },
  { title: 'Ein Einsatz geht ein', picture: 'mission', text: 'Neue Einsätze erscheinen auf der Karte und in der Liste. Dort steht, was gebraucht wird, zum Beispiel ein Löschfahrzeug.' },
  { title: 'Du alarmierst', picture: 'alarm', text: 'Du hakst passende Fahrzeuge an und drückst „Alarmieren“. Sie fahren auf echten Straßen zum Einsatz und arbeiten ihn ab.' },
  { title: 'Credits verdienen und wachsen', picture: 'credits', text: 'Danach kommen die Credits. Damit kaufst du Fahrzeuge, baust die Wache aus und gewinnst neues Personal. So schaffst du größere Einsätze, und die bringen mehr ein.' },
  { title: 'Ich zeige dir jeden Schritt', picture: 'guide', text: 'Du musst dir nichts merken. Der Knopf, der als Nächstes dran ist, leuchtet gelb, und ein Pfeil zeigt darauf. Daneben steht, was passiert. Kaputt machen kannst du nichts.' },
]
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const index = ref(0)
const page = computed(() => PAGES[index.value]!)
const last = computed(() => index.value === PAGES.length - 1)
const first = computed(() => ![...game.buildings.values()].some((b) => !b.allianceId))

function end() {
  emit('close')
  if (first.value) game.dialog = { kind: 'start' }
}
</script>

<template>
  <BaseDialog title="So funktioniert das Spiel" @close="emit('close')">
    <section class="page" aria-live="polite">
      <GuidePicture :name="page.picture" />
      <h3>{{ page.title }}</h3>
      <p>{{ page.text }}</p>
    </section>
    <template #footer>
      <span class="dots" role="img" :aria-label="`Seite ${index + 1} von ${PAGES.length}`"><i v-for="(p, i) in PAGES" :key="p.title" :class="{ on: i === index }" /></span>
      <button class="btn" :disabled="!index" @click="index--">Zurück</button>
      <button v-if="!last" class="btn btn-primary glow" @click="index++">Weiter</button>
      <button v-else class="btn btn-primary glow" @click="end">{{ first ? 'Erste Wache bauen' : 'Fertig' }}</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.page { display: grid; gap: 12px; padding: 18px 20px 22px; }
h3 { font-size: 22px; }
p { min-height: 4.4em; font-size: 16px; line-height: 1.5; }
.dots { display: flex; gap: 7px; align-items: center; margin-right: auto; }
.dots i { width: 9px; height: 9px; border-radius: 50%; background: #555; }
.dots .on { background: var(--guide); }
</style>
