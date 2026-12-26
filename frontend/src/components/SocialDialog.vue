<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { SocialSource } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Social-Media-Accounts wählen hier, mit wessen Wachen sie eine Zeit lang spielen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const query = ref('')
const found = ref<SocialSource[]>()
const chosen = ref<SocialSource>()
const busy = ref(false)
let timer: ReturnType<typeof setTimeout> | undefined
let asked = 0

async function search() {
  const mine = ++asked
  const result = await game.attempt(() => api.socialAccounts(query.value))
  if (mine === asked) found.value = result ?? []
}
watch(query, () => {
  clearTimeout(timer)
  timer = setTimeout(() => void search(), 250)
})
onBeforeUnmount(() => clearTimeout(timer))
void search()

async function start(source: SocialSource) {
  busy.value = true
  if (await game.attempt(() => api.openSession(source.id))) location.reload()
  else busy.value = false
}
</script>

<template>
  <BaseDialog title="Temporäre Sitzung" @close="emit('close')">
    <section class="page">
      <p>Spiele mit den Wachen eines anderen Accounts, zum Beispiel für ein Video. Deine eigenen Wachen sind solange ausgeblendet.</p>
      <p class="muted">Du bekommst eine Kopie. Beim Original ändert sich nichts, der Account erhält nur eine Nachricht ins Postfach. Am Ende wird die Kopie gelöscht.</p>
      <label class="field">Account suchen <input v-model="query" class="input" type="search" maxlength="40" autocomplete="off" /></label>
      <p v-if="found && !found.length" class="muted">Kein Account mit Wachen gefunden.</p>
      <ul v-else-if="found">
        <li v-for="s in found" :key="s.id">
          <button type="button" class="row" :aria-pressed="chosen?.id === s.id" @click="chosen = s">
            <strong>{{ s.name }}</strong><span>{{ formatNumber(s.buildings) }} Gebäude, {{ formatNumber(s.vehicles) }} Fahrzeuge</span>
          </button>
        </li>
      </ul>
    </section>
    <template #footer>
      <button class="btn" :disabled="busy" @click="emit('close')">Abbrechen</button>
      <button class="btn btn-primary" :disabled="busy || !chosen" @click="chosen && start(chosen)">{{ chosen ? `Mit ${chosen.name} beginnen` : 'Account auswählen' }}</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.page { display: grid; gap: 10px; padding: 16px 18px 20px; }
.page p { margin: 0; }
.field { display: grid; gap: 4px; }
ul { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
.row { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 2px 14px; width: 100%; padding: 9px 12px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); color: var(--text); text-align: left; }
.row:hover { background: var(--surface-3); }
.row[aria-pressed='true'] { border-color: var(--brand-red); }
.row span { color: var(--text-muted); }
</style>
