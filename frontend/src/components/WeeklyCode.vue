<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import { keepCode, needsLink } from '@/weeklyCode'

/** Feld für den Wochencode, den es nur auf Discord gibt. Ohne laufenden Code erscheint nichts. */
const props = defineProps<{ brought?: string; /** Der Knopf zum Verknüpfen steht schon daneben. */ asking?: boolean }>()
const game = useGame()
const offer = computed(() => game.world.discord)
const code = computed(() => offer.value?.code)
/** Kann der Bot gerade keinen neuen schreiben, gilt der alte über den Termin hinaus. */
const next = computed(() => (Date.parse(code.value?.nextAt ?? '') > game.now ? `voraussichtlich am ${formatDateTime(code.value!.nextAt)} Uhr` : 'bald'))
const typed = ref(props.brought ?? '')
const busy = ref(false)
const error = ref('')
const blocked = computed(() => needsLink(offer.value))
// Auch wer das Fenster schließt und sich in den Einstellungen verknüpft, findet den Code danach eingetragen.
if (blocked.value) keepCode(typed.value)

async function redeem() {
  busy.value = true
  error.value = ''
  try {
    const result = await api.redeemWeeklyCode(typed.value.trim())
    game.setDiscord(result.offer)
    game.toast(`Wochencode eingelöst: ${formatNumber(result.credits)} Credits für dich`, 'success')
    typed.value = ''
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unbekannter Fehler'
  }
  busy.value = false
}
</script>

<template>
  <section v-if="code" class="weekly">
    <header>
      <h3>Exklusiver Wochencode von Discord</h3>
      <strong v-if="!code.redeemed">{{ formatNumber(code.credits) }} Credits</strong>
    </header>
    <p v-if="code.redeemed">✓ Eingelöst. Der nächste Code kommt {{ next }} auf Discord.</p>
    <template v-else>
      <p>Jede Woche steht im Kanal „wochencode“ ein neuer Code, den es nirgendwo sonst gibt. Er gilt, bis der nächste kommt, {{ next }}.</p>
      <template v-if="blocked">
        <p><strong>Nur mit Verknüpfung:</strong> Einlösen kannst du ihn, sobald dein Spielkonto mit Discord verknüpft ist.</p>
        <p v-if="!offer?.open" class="muted">Zurzeit lässt sich kein Konto verknüpfen. Versuche es später noch einmal.</p>
        <div v-else-if="!asking"><button class="btn btn-primary" :disabled="!!viewedPlayer" @click="game.dialog = { kind: 'discordAsk' }">Mit Discord verknüpfen</button></div>
      </template>
      <form v-else @submit.prevent="redeem">
        <input v-model="typed" class="input" aria-label="Wochencode" placeholder="Code von Discord" autocomplete="off" autocapitalize="characters" spellcheck="false" maxlength="40" required />
        <button class="btn btn-primary" :disabled="busy || !typed.trim() || !!viewedPlayer">Einlösen</button>
        <a v-if="offer?.invite" class="btn" :href="offer.invite" target="_blank" rel="noopener noreferrer">Code auf Discord holen</a>
      </form>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
    </template>
  </section>
</template>

<style scoped>
.weekly { display: grid; gap: 8px; }
header { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 12px; }
h3 { margin: 0 auto 0 0; font-size: 16px; }
header strong { color: #fff; font: 700 20px var(--font-head); font-variant-numeric: tabular-nums; }
p { margin: 0; }
form { display: flex; flex-wrap: wrap; gap: 8px; }
.input { flex: 1 1 200px; max-width: 280px; padding: 8px 10px; font-size: 16px; text-transform: uppercase; }
.input::placeholder { text-transform: none; }
a.btn { color: inherit; text-decoration: none; }
.error { padding: 8px 10px; background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); color: #fff; }
</style>
