<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { allowDevice, loadDevices } from '@/lib/device'
import BaseDialog from './BaseDialog.vue'
import LegalLinks from './LegalLinks.vue'

/** Fragt einmal, ob das Spiel technische Daten speichern darf. Beide Antworten sind gleich leicht zu geben. */
const props = defineProps<{ team?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const again = ref(false)
/** Erst wenn der Spieler die Seite wirklich vor sich hat, gilt die Frage des Teams als gesehen. */
function seen() {
  if (!props.team || document.hidden) return
  document.removeEventListener('visibilitychange', seen)
  api.deviceAskShown().catch(() => undefined)
}
document.addEventListener('visibilitychange', seen)
onBeforeUnmount(() => document.removeEventListener('visibilitychange', seen))
onMounted(async () => {
  seen()
  const state = await loadDevices(game.me!.id).catch(() => undefined)
  again.value = !!state?.allowed && !state.personal
})
async function answer(allowed: boolean) {
  busy.value = true
  const done = await game.attempt(async () => { await allowDevice(game.me!.id, allowed); return true })
  busy.value = false
  if (!done) return
  game.toast(allowed ? 'Danke, das hilft uns weiter' : 'Alles klar, wir speichern nichts davon', 'success')
  emit('close')
}
</script>

<template>
  <BaseDialog title="Dürfen wir technische Daten deiner Geräte speichern?" @close="emit('close')">
    <div class="ask">
      <p v-if="team">Diese Frage kommt von unserem Team, zum Beispiel weil das Spiel bei dir ruckelt. Du darfst Nein sagen.</p>
      <p v-if="again" class="again">Du hast das schon einmal erlaubt. Neu ist, dass unser Team die Daten auch bei deinem Konto sieht. Deshalb fragen wir noch einmal. Bis du antwortest, zählen deine Geräte nur in den Statistiken mit.</p>
      <p>Das Spiel soll überall flüssig laufen, auch auf älteren Geräten. Dafür müssen wir wissen, womit ihr spielt und wo es ruckelt.</p>
      <div class="lists">
        <section>
          <h3>Das speichern wir</h3>
          <ul>
            <li>Name der Grafikkarte (GPU)</li>
            <li>Zahl der Prozessorkerne (CPU)</li>
            <li>Ungefährer Arbeitsspeicher (RAM)</li>
            <li>Art des Geräts, Betriebssystem, Browser und Version</li>
            <li>Größe und Anzeigefaktor des Bildschirms</li>
            <li>Eingestellte Grafik und Bilder je Sekunde</li>
            <li>Wann du zuletzt darauf gespielt hast</li>
            <li>Eine zufällige Nummer, damit jedes Gerät nur einmal zählt. Sie liegt auch in deinem Browser</li>
          </ul>
        </section>
        <section>
          <h3>Das bleibt bei dir</h3>
          <ul>
            <li>Dateien, Programme und besuchte Seiten</li>
            <li>Dein Standort</li>
            <li>Seriennummern und Namen deiner Geräte</li>
          </ul>
        </section>
      </div>
      <p>Die Daten gehören zu deinem Konto und bleiben bei uns. <strong>Unser Team kann sie auf der Seite deines Kontos sehen, zusammen mit deinem Spielernamen.</strong> In den Statistiken stehen nur Zahlen über alle Geräte zusammen. Spielst du auf einem Gerät 180 Tage nicht mehr, löschen wir es.</p>
      <p>Das ist freiwillig, ohne Nachteile und gilt für alle Geräte, auf denen du dich anmeldest. In den Einstellungen unter „Konto“ siehst du alles, was gespeichert ist, und kannst es jederzeit wieder abschalten. Bist du jünger als 16, frag vorher deine Eltern.</p>
      <div class="buttons">
        <button class="btn" :disabled="busy" @click="answer(true)">Ja, erlauben</button>
        <button class="btn" :disabled="busy" @click="answer(false)">Nein, nicht speichern</button>
        <span class="legal"><LegalLinks /></span>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.ask { display: grid; gap: 14px; padding: 16px 18px 18px; }
p { margin: 0; }
.lists { display: grid; gap: 14px 24px; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); padding: 14px 16px; background: var(--surface-2); border-radius: var(--radius); }
h3 { margin: 0 0 6px; font: 600 17px var(--font-head); }
ul { display: grid; gap: 4px; margin: 0; padding-left: 18px; }
li::marker { color: var(--brand-red); }
.buttons { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.buttons .btn { flex: 1 1 150px; max-width: 220px; }
.legal { display: flex; gap: 14px; margin-left: auto; }
.legal :deep(a) { color: var(--text-muted); }
</style>
