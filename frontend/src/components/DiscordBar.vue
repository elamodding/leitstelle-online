<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import { viewedPlayer } from '@/lib/api'
import { codeOpen, discordCredits, hintFor, offerFor, readSeen, writeSeen } from '@/weeklyCode'
import UiIcon from './UiIcon.vue'

/** Lädt oben im Spiel auf den Discord ein und meldet dort jeden neuen Wochencode. */
const game = useGame()
const seen = ref(readSeen())
const offer = computed(() => offerFor(game.me, game.world.discord, !!viewedPlayer))
const hint = computed(() => (hintFor(offer.value, seen.value, game.now)))
const fresh = computed(() => codeOpen(offer.value))
function hide() {
  seen.value = { at: game.serverNow(), code: offer.value?.code?.id }
  writeSeen(seen.value)
}
</script>

<template>
  <p v-if="hint" class="bar" role="status">
    <span v-if="hint === 'CODE'" class="text"><strong>Neuer Wochencode, exklusiv auf unserem Discord:</strong> {{ formatNumber(offer!.code!.credits) }} Credits liegen für dich bereit.</span>
    <span v-else class="text">
      <template v-if="offer!.code"><strong>Exklusive Codes nur auf Discord:</strong> jede Woche {{ formatNumber(offer!.code.credits) }} Credits<template v-if="offer!.reward">, dazu einmalig {{ formatNumber(offer!.reward) }} fürs Verknüpfen</template>.</template>
      <template v-else><strong>Komm auf unseren Discord</strong><template v-if="offer!.reward"> und hol dir {{ formatNumber(offer!.reward) }} Credits fürs Verknüpfen</template>.</template>
    </span>
    <button v-if="hint === 'JOIN'" class="btn btn-small btn-primary" @click="game.dialog = { kind: 'discordAsk' }">{{ discordCredits(offer) ? 'Credits sichern' : 'Ansehen' }}</button>
    <a v-else-if="offer!.invite" class="btn btn-small" :href="offer!.invite" target="_blank" rel="noopener noreferrer">Zum Discord</a>
    <button v-if="hint === 'CODE' && fresh" class="btn btn-small btn-primary" @click="game.dialog = { kind: 'rewards' }">Code eingeben</button>
    <button class="btn btn-small" aria-label="Hinweis auf Discord schließen" @click="hide"><UiIcon name="close" /></button>
  </p>
</template>

<style scoped>
.bar { display: flex; flex-wrap: wrap; justify-content: center; align-items: center; gap: 4px 12px; margin: 0; padding: 5px 12px; background: linear-gradient(90deg, #4a0d10, var(--surface-3) 60%); border-bottom: 1px solid var(--brand-red); color: #fff; }
.text { min-width: 0; overflow-wrap: anywhere; }
a.btn { color: inherit; text-decoration: none; }
</style>
