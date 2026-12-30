<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../../api'
import { LINES } from '../../../discord'
import { useAdmin } from '../../../store'
import type { DiscordAway, DiscordOptions } from '../../../types'

/** Direktnachricht an verknüpfte Spieler, die länger nicht gespielt haben. */
const form = defineModel<DiscordOptions>({ required: true })
const props = defineProps<{ ready: boolean; saved: DiscordOptions['life']['away'] }>()
const admin = useAdmin()
const numbers = ref<DiscordAway>()
const busy = ref(false)
const away = computed(() => form.value.life.away)
const pending = computed(() => JSON.stringify(away.value) !== JSON.stringify(props.saved))
// Ein Umbruch im Text steht als \n in der Zeile, denn jede Zeile des Feldes ist eine eigene Nachricht.
const texts = computed({
  get: () => LINES.text(away.value.texts.map((t) => t.replace(/\n/g, '\\n'))),
  set: (text) => { away.value.texts = LINES.list(text).map((t) => t.replace(/\\n/g, '\n')) },
})

async function load() {
  numbers.value = await admin.attempt(adminApi.discordAway) ?? numbers.value
}
onMounted(load)
watch(() => JSON.stringify(props.saved), load)
async function test() {
  busy.value = true
  const sent = await admin.attempt(async () => {
    await adminApi.discordAwayTest()
    return true
  })
  busy.value = false
  if (sent) admin.notify('Schau in deine Direktnachrichten auf Discord')
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Erinnerung nach Pause</h2>
      <label class="check"><input v-model="away.on" type="checkbox" /> Der Bot schreibt verknüpften Spielern, die länger nicht gespielt haben</label>
      <label class="field">Nach so vielen Tagen ohne Spiel <input v-model.number="away.days" class="input" type="number" min="2" max="365" required /></label>
      <p class="muted">Jeder bekommt je Pause eine Direktnachricht, die nächste erst, wenn er wieder gespielt hat und erneut so lange weg war. Der Bot schreibt von 10 bis 20 Uhr und höchstens zwei Spielern in der Minute, weil Discord viele Nachrichten auf einmal für Werbung hält.</p>
      <p class="muted">Unter der Nachricht stehen ein Knopf ins Spiel und einer zum Abschalten. Gesperrte Spieler und Social-Media-Accounts bekommen keine.</p>
      <label class="field">Texte, je Zeile: Überschrift | Text <textarea v-model.lazy="texts" class="input" rows="16" /></label>
      <p class="muted">{name} ist der Spieler, {tage} die Zahl der Tage, \n beginnt eine neue Zeile. **So** wird Text fett. Zurzeit {{ away.texts.length }} Texte, jeder Spieler bekommt sie der Reihe nach.</p>
    </section>

    <section class="box">
      <h2>Stand</h2>
      <dl v-if="numbers" class="numbers">
        <dt>Warten auf ihre Nachricht</dt><dd>{{ saved.on ? formatNumber(numbers.waiting) : 'aus' }}</dd>
        <dt>Erinnert</dt><dd>{{ formatNumber(numbers.reminded) }}</dd>
        <dt>Danach zurückgekommen</dt><dd>{{ formatNumber(numbers.back) }}</dd>
        <dt>Nachricht kam nicht an</dt><dd>{{ formatNumber(numbers.closed) }}</dd>
        <dt>Haben die Erinnerung abgeschaltet</dt><dd>{{ formatNumber(numbers.off) }}</dd>
      </dl>
      <p class="muted">Es zählt je Spieler die letzte Nachricht. Meist kommt sie nicht an, weil er keine Direktnachrichten annimmt oder den Discord verlassen hat. Während einer Wartung schreibt der Bot niemandem.</p>
      <div class="actions"><button type="button" class="btn" :disabled="busy || !ready || pending" @click="test">Probe an mich schicken</button></div>
      <p class="muted">{{ !ready ? 'Der Bot ist nicht verbunden.' : pending ? 'Speichere zuerst deine Änderungen.' : 'Schickt dir einen zufälligen Text. Dein eigenes Spielkonto muss mit Discord verknüpft sein.' }}</p>
    </section>
  </div>
</template>

<style scoped>
.numbers { display: grid; grid-template-columns: 1fr auto; gap: 6px 16px; margin: 0; }
.numbers dd { margin: 0; text-align: right; font-variant-numeric: tabular-nums; font-weight: 600; }
</style>
