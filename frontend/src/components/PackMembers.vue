<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { useGraphics } from '@/graphics'
import { api } from '@/lib/api'
import type { PackMember } from '@/lib/types'

/** Wer an einem Grafikpack mitarbeitet. Der Besitzer (`own`) lädt ein und entfernt, alle anderen können gehen. */
const props = defineProps<{ pack: { id: number; name: string; members: PackMember[] }; own?: boolean }>()
const MAX = 10
const game = useGame()
const { overview, busy, run } = useGraphics()
const name = ref('')
const leaving = ref(false)

async function invite() {
  if (!await run(() => api.inviteToPack(props.pack.id, name.value.trim()))) return
  name.value = ''
  game.toast('Hinzugefügt. Der Spieler bekommt eine Nachricht ins Postfach.', 'success')
}
</script>

<template>
  <details class="members" :open="!own">
    <summary>Mitarbeiter ({{ pack.members.length }})</summary>
    <ul v-if="pack.members.length">
      <li v-for="m in pack.members" :key="m.id">{{ m.name }}
        <button v-if="own" class="btn btn-small" :aria-label="`${m.name} entfernen`" :disabled="busy" @click="run(() => api.removeFromPack(pack.id, m.id))">Entfernen</button>
      </li>
    </ul>
    <template v-if="own">
      <form v-if="!overview?.blocked && pack.members.length < MAX" @submit.prevent="invite">
        <input v-model="name" class="input" maxlength="50" placeholder="Name des Spielers" aria-label="Name des Spielers" />
        <button class="btn" :disabled="busy || !name.trim()">Hinzufügen</button>
      </form>
      <p class="muted">Mitarbeiter bearbeiten das Pack mit und können es selbst verwenden. Einreichen und löschen kannst nur du. Ihre Bilder zählen zu deinem Speicherplatz.</p>
    </template>
    <div v-else-if="leaving" class="leave">
      <p>Danach verwenden dein Konto und deine Wachen das Pack nicht mehr.</p>
      <button class="btn btn-primary" :disabled="busy" @click="run(() => api.removeFromPack(pack.id, game.me!.id))">Verlassen</button>
      <button class="btn" @click="leaving = false">Abbrechen</button>
    </div>
    <button v-else class="btn btn-quiet" @click="leaving = true">Nicht mehr mitarbeiten</button>
  </details>
</template>

<style scoped>
.members { display: grid; gap: 7px; padding-top: 7px; border-top: 1px solid var(--line); }
summary { cursor: pointer; padding: 4px 0; }
ul { display: flex; flex-wrap: wrap; gap: 6px; margin: 6px 0; padding: 0; list-style: none; }
li { display: flex; align-items: center; gap: 8px; padding: 3px 4px 3px 10px; background: var(--surface-3); border-radius: var(--radius); }
form { display: flex; gap: 6px; margin: 6px 0; }
form .input { flex: 1; min-width: 0; }
.leave { display: flex; flex-wrap: wrap; gap: 6px; }
.leave p { flex: 1 1 100%; margin: 0; }
</style>
