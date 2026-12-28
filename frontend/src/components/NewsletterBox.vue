<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { lossText, offerText, savedText } from '@/newsletter'
import type { NewsletterState } from '@/lib/types'

/** Newsletter an- und abschalten. Mit `offer` nur als Hinweis, solange er noch Credits bringt. */
defineProps<{ offer?: boolean }>()
const game = useGame()
const state = ref<NewsletterState>()
const busy = ref(false)
/** Fragt nach, bevor das Abbestellen Credits kostet. */
const asking = ref(false)

onMounted(async () => {
  if (!viewedPlayer) state.value = await api.newsletter().catch(() => undefined)
})
async function save(active: boolean) {
  if (!active && state.value?.loss && !asking.value) {
    asking.value = true
    return
  }
  busy.value = true
  const done = await game.attempt(() => api.saveNewsletter(active))
  busy.value = false
  asking.value = false
  if (!done) return
  state.value = done.newsletter
  game.toast(savedText(active, done.credits), 'success')
}
</script>

<template>
  <section v-if="state && (offer ? !state.active && state.reward && state.available : state.active || state.available)" class="newsletter" :class="{ offer }">
    <h3>Newsletter</h3>
    <p class="muted">Per E-Mail erfährst du, was sich mit einem Update ändert, wann Events und besondere Belohnungen starten und was es Neues vom Team gibt.</p>
    <template v-if="state.active">
      <p>✓ Aktiviert</p>
      <p v-if="!state.verified" class="muted">Es kommt nichts an, solange deine E-Mail-Adresse nicht bestätigt ist.</p>
      <p v-if="asking" role="alert">{{ lossText(state) }}</p>
      <div class="buttons">
        <button type="button" class="btn btn-small" :disabled="busy" @click="save(false)">{{ asking ? 'Trotzdem abbestellen' : 'Abbestellen' }}</button>
        <button v-if="asking" type="button" class="btn btn-small btn-primary" @click="asking = false">Behalten</button>
      </div>
    </template>
    <template v-else>
      <p v-if="state.reward" class="gift">{{ offerText(state) }}</p>
      <div v-if="state.verified" class="buttons"><button type="button" class="btn btn-small btn-primary" :disabled="busy" @click="save(true)">Newsletter aktivieren</button></div>
      <p v-else-if="!offer" class="muted">Bestätige zuerst oben deine E-Mail-Adresse.</p>
      <div v-else class="buttons"><button type="button" class="btn btn-small" @click="game.dialog = { kind: 'settings', tab: 'account' }">Zuerst E-Mail-Adresse bestätigen</button></div>
    </template>
  </section>
</template>

<style scoped>
.newsletter { display: grid; gap: 8px; border-top: 1px solid var(--line, #333); margin: 0 16px; padding: 14px 0 16px; }
.newsletter.offer { margin: 0; padding: 14px; border-top: 0; border-bottom: 1px solid var(--line); }
h3, p { margin: 0; }
.offer h3 { font-size: 16px; }
.gift { font-weight: 600; color: var(--credits, #7ddc8a); }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
