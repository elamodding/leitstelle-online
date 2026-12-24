<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock } from '@/lib/format'
import type { DiscordAccount, DiscordCode } from '@/lib/types'

/** Verknüpft das Spielkonto mit Discord. Ohne eingerichteten Bot erscheint hier nichts. */
const PAUSE_MS = 4_000
const game = useGame()
const account = ref<DiscordAccount>()
const code = ref<DiscordCode>()
const busy = ref(false)
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

onMounted(async () => {
  account.value = await api.discord().catch(() => undefined)
})
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})

/** Solange ein Code gilt, fragt die Seite nach, ob er schon eingegeben wurde. */
async function watchCode() {
  if (closed || !code.value) return
  if (Date.parse(code.value.expiresAt) < Date.now()) {
    code.value = undefined
    return
  }
  const now = await api.discord().catch(() => undefined)
  if (now?.name) {
    account.value = now
    code.value = undefined
    game.toast(`Mit Discord verknüpft: ${now.name}`, 'success')
  } else if (!closed) timer = setTimeout(watchCode, PAUSE_MS)
}
async function request() {
  busy.value = true
  code.value = await game.attempt(api.discordCode)
  busy.value = false
  clearTimeout(timer)
  timer = setTimeout(watchCode, PAUSE_MS)
}
async function unlink() {
  busy.value = true
  const now = await game.attempt(api.discordUnlink)
  busy.value = false
  if (now) account.value = now
}
</script>

<template>
  <section v-if="account && (account.available || account.name)" class="discord">
    <h3>Discord</h3>
    <template v-if="account.name">
      <p>Verknüpft mit <strong>{{ account.name }}</strong>. Deine Tickets erscheinen auch auf unserem Discord-Server.</p>
      <div class="buttons">
        <a v-if="account.invite" class="btn btn-small" :href="account.invite" target="_blank" rel="noopener noreferrer">Discord öffnen</a>
        <button type="button" class="btn btn-small" :disabled="busy" @click="unlink">Verknüpfung lösen</button>
      </div>
    </template>
    <template v-else>
      <p class="muted">Mit der Verknüpfung bekommst du auf Discord die Rolle deiner Stufe und kannst deine Tickets auch dort beantworten.</p>
      <p v-if="code" role="status">Gib auf Discord <code>/verknuepfen</code> ein und dazu diesen Code, er gilt bis {{ formatClock(code.expiresAt) }}:<strong class="code">{{ code.code }}</strong></p>
      <div class="buttons">
        <button type="button" class="btn btn-small" :disabled="busy" @click="request">{{ code ? 'Neuer Code' : 'Code holen' }}</button>
        <a v-if="account.invite" class="btn btn-small" :href="account.invite" target="_blank" rel="noopener noreferrer">Discord-Server beitreten</a>
      </div>
    </template>
  </section>
</template>

<style scoped>
.discord { display: grid; gap: 8px; border-top: 1px solid var(--line, #333); margin: 0 16px; padding: 14px 0 16px; }
.discord h3, .discord p { margin: 0; }
a.btn { text-decoration: none; color: inherit; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
.code { display: block; margin-top: 6px; font: 700 1.5rem ui-monospace, monospace; letter-spacing: 0.15em; user-select: all; }
</style>
