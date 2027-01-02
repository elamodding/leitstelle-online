<script setup lang="ts">
import { ref } from 'vue'
import { RESTORE_HINT, linkedText, useDiscordLink } from '@/discordLink'
import { useGame } from '@/game'
import { formatClock, formatNumber } from '@/lib/format'

/** Verknüpft das Spielkonto mit Discord. Ohne eingerichteten Bot erscheint hier nichts. */
const game = useGame()
let waiting = false
const { account, code, busy, copied, copy, request, login, unlink, remind, withdraw } = useDiscordLink((now, before) => {
  if (!now.name || !waiting) return
  game.toast(linkedText(now, before), 'success')
  waiting = false
})
const asking = ref(false)

function hold() {
  waiting = true
  return request()
}
async function release() {
  if (account.value?.required && !asking.value) {
    asking.value = true
    return
  }
  asking.value = false
  // Ohne Verknüpfung führt der Neustart zur Seite, auf der man sie nachholt.
  if ((await unlink())?.required) void game.start()
}
</script>

<template>
  <section v-if="account && (account.available || account.name)" class="discord">
    <h3>Discord</h3>
    <template v-if="account.name">
      <p>Verknüpft mit <strong>{{ account.name }}</strong>. Deine Tickets erscheinen auch auf unserem Discord-Server.</p>
      <label v-if="account.awayDays" class="remind">
        <input type="checkbox" :checked="account.away" :disabled="busy" @change="remind(($event.target as HTMLInputElement).checked)" />
        <span>Schreib mir auf Discord, wenn ich {{ account.awayDays }} Tage nicht gespielt habe</span>
      </label>
      <p v-if="account.restore === 'ALLOWED'">Wird unser Server zerstört oder zieht um, holt der Bot dich auf den neuen. <button type="button" class="link" :disabled="busy" @click="withdraw">Erlaubnis zurückziehen</button></p>
      <template v-else-if="account.restore === 'ASK' && account.login">
        <p>Darf der Bot dich auf den neuen Server holen, falls unserer zerstört wird oder umzieht?</p>
        <div class="buttons"><button type="button" class="btn btn-small btn-primary" :disabled="busy" @click="login">Auf Discord erlauben</button></div>
      </template>
      <p v-if="account.required" class="muted">Ohne Verknüpfung kannst du nicht spielen. Löse sie nur, wenn du ein anderes Discord-Konto verknüpfen willst.</p>
      <div class="buttons">
        <a v-if="account.invite" class="btn btn-small" :href="account.invite" target="_blank" rel="noopener noreferrer">Discord öffnen</a>
        <button type="button" class="btn btn-small" :disabled="busy" @click="release" @blur="asking = false">{{ asking ? 'Wirklich lösen?' : 'Verknüpfung lösen' }}</button>
      </div>
    </template>
    <template v-else>
      <p v-if="account.reward" class="gift">Einmalig {{ formatNumber(account.reward) }} Credits für dich</p>
      <p class="muted">Mit der Verknüpfung bekommst du auf Discord die Rolle deiner Stufe und kannst deine Tickets auch dort beantworten.</p>
      <div v-if="account.login" class="buttons">
        <button type="button" class="btn btn-small btn-primary" :disabled="busy" @click="login">Mit Discord verknüpfen</button>
        <a v-if="account.invite" class="btn btn-small" :href="account.invite" target="_blank" rel="noopener noreferrer">Discord-Server beitreten</a>
      </div>
      <p v-if="account.login" class="muted">Du bestätigst auf der Seite von Discord und kommst von selbst zurück. <template v-if="account.restore === 'ASK'">{{ RESTORE_HINT }} </template>Oder nimm einen Code:</p>
      <p v-if="code" role="status">Drücke auf Discord im Kanal „konto-verknüpfen“ auf „Code eingeben“ oder schreibe <code>/verknuepfen</code>, dazu diesen Code. Er gilt bis {{ formatClock(code.expiresAt) }} Uhr:<strong class="code">{{ code.code }}</strong></p>
      <div class="buttons">
        <button v-if="code" type="button" class="btn btn-small btn-primary" @click="copy">{{ copied ? 'Kopiert' : 'Kopieren' }}</button>
        <button type="button" class="btn btn-small" :disabled="busy" @click="hold">{{ code ? 'Neuer Code' : 'Code holen' }}</button>
        <a v-if="account.invite && !account.login" class="btn btn-small" :href="account.invite" target="_blank" rel="noopener noreferrer">Discord-Server beitreten</a>
      </div>
    </template>
  </section>
</template>

<style scoped>
.discord { display: grid; gap: 8px; border-top: 1px solid var(--line, #333); margin: 0 16px; padding: 14px 0 16px; }
.discord h3, .discord p { margin: 0; }
.remind { display: flex; align-items: flex-start; gap: 8px; cursor: pointer; }
.gift { font-weight: 600; color: var(--credits, #7ddc8a); }
a.btn { text-decoration: none; color: inherit; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
.code { display: block; margin-top: 6px; font: 700 1.5rem ui-monospace, monospace; letter-spacing: 0.15em; user-select: all; }
</style>
