<script setup lang="ts">
import { ref } from 'vue'
import { useDeck } from '@/deck'
import { useGame } from '@/game'
import { PLUGIN_FILE, spellCode } from '@/lib/deck'
import { formatClock, formatMoment } from '@/lib/format'

/** Plugin herunterladen, mit einem Code verbinden, verbundene Geräte ansehen und trennen. */
const game = useGame()
const deck = useDeck()
void deck.load()
const busy = ref(false)
const asking = ref<number>()
async function once(action: () => Promise<unknown>) {
  busy.value = true
  await action()
  busy.value = false
}
async function remove(id: number) {
  if (asking.value !== id) return void (asking.value = id)
  asking.value = undefined
  await once(() => deck.remove(id))
}
const address = location.origin
</script>

<template>
  <section class="deck">
    <p v-if="game.me?.session" class="empty">In einer temporären Sitzung lässt sich kein Stream Deck verbinden.</p>
    <p v-else-if="!deck.available" class="empty">Das Stream Deck ist zurzeit abgeschaltet.</p>
    <template v-else>
      <p>Lege Notruf, Sprechwünsche, AAO-Vorlagen, „Alarmieren“, einzelne Fahrzeuge und vieles mehr auf die Tasten deines Stream Decks. Sie zeigen immer den aktuellen Stand, zum Beispiel wie viele Einsätze noch Hilfe brauchen. Drückst du eine Taste, passiert es hier im Spiel.</p>
      <ol>
        <li>
          <strong>Plugin installieren</strong>
          <span>Lade die Datei herunter und öffne sie mit einem Doppelklick. Du brauchst die App „Stream Deck“ ab Version 7.1 für Windows oder macOS.</span>
          <a class="btn btn-small btn-primary" :href="PLUGIN_FILE" download>Plugin herunterladen</a>
        </li>
        <li>
          <strong>Taste anlegen</strong>
          <span>Zieh in der App „Stream Deck“ rechts aus dem Bereich „Leitstelle-Live“ eine Taste auf dein Gerät und klicke sie an.</span>
        </li>
        <li>
          <strong>Verbinden</strong>
          <span>Hol dir hier einen Code und gib ihn in der App unter der Taste ein. Dein Passwort braucht das Plugin nie.<template v-if="address !== 'https://leitstelle-live.de'"> Adresse des Spiels: {{ address }}</template></span>
          <p v-if="deck.code" class="code" role="status"><strong>{{ spellCode(deck.code.code) }}</strong><small>gilt bis {{ formatClock(deck.code.expiresAt) }} und nur einmal</small></p>
          <button type="button" class="btn btn-small" :disabled="busy" @click="once(deck.fetchCode)">{{ deck.code ? 'Neuer Code' : 'Code holen' }}</button>
        </li>
      </ol>
      <p class="muted">Lass das Spiel im Browser geöffnet, das Fenster darf dabei im Hintergrund liegen.</p>
    </template>
    <template v-if="deck.state?.devices.length">
      <h3>Verbunden</h3>
      <ul>
        <li v-for="device in deck.state.devices" :key="device.id">
          <span><strong>{{ device.name }}</strong><small>verbunden {{ formatMoment(device.createdAt, game.now) }}, zuletzt benutzt {{ formatMoment(device.lastUsedAt, game.now) }}</small></span>
          <button type="button" class="btn btn-small" :disabled="busy" @click="remove(device.id)" @blur="asking = undefined">{{ asking === device.id ? 'Wirklich trennen?' : 'Trennen' }}</button>
        </li>
      </ul>
    </template>
  </section>
</template>

<style scoped>
.deck { display: grid; gap: 14px; padding: 14px 16px 18px; }
.deck p, h3 { margin: 0; }
ol, ul { display: grid; gap: 14px; margin: 0; padding: 0; list-style: none; }
ol { counter-reset: step; }
ol li { position: relative; display: grid; justify-items: start; gap: 6px; padding-left: 40px; counter-increment: step; }
ol li::before { content: counter(step); position: absolute; left: 0; top: 0; width: 26px; height: 26px; background: var(--brand-red); border-radius: var(--radius); color: #fff; font-weight: 700; line-height: 26px; text-align: center; }
a.btn { text-decoration: none; }
.code strong { display: block; font: 700 1.7rem ui-monospace, monospace; letter-spacing: 0.12em; user-select: all; }
small { display: block; color: var(--text-muted); }
ul { gap: 0; }
ul li { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 10px 0; border-top: 1px solid var(--line); }
</style>
