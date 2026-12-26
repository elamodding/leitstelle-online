<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { forgetInvite, invitedBy, rewardText } from '@/creator'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import BaseDialog from './BaseDialog.vue'

/** Fragt Spieler, die schon vor den Creator-Codes registriert waren, ob sie einen nachtragen möchten. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const code = ref(invitedBy())
const busy = ref(false)
const error = ref('')
onMounted(forgetInvite)

async function redeem() {
  busy.value = true
  error.value = ''
  try {
    const reward = await api.redeemCreator(code.value.trim())
    game.toast(`Creator-Code eingelöst: ${rewardText(reward)}`, 'success')
    emit('close')
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unbekannter Fehler'
  }
  busy.value = false
}
async function decline() {
  busy.value = true
  await game.attempt(api.declineCreator)
  emit('close')
}
</script>

<template>
  <BaseDialog title="Hast du einen Creator-Code?" @close="emit('close')">
    <form @submit.prevent="redeem">
      <p>Bist du durch einen Creator auf Leitstelle-Live gekommen? Trag den Code hier nach. Dafür bekommst du eine Belohnung, und für den Creator zählt deine Registrierung mit.</p>
      <label>Creator-Code <input v-model="code" class="input" autocomplete="off" autocapitalize="none" spellcheck="false" maxlength="40" required autofocus /></label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <div class="buttons">
        <button class="btn btn-primary" :disabled="busy || !code.trim()">Code einlösen</button>
        <button type="button" class="btn" :disabled="busy" @click="emit('close')">Später</button>
        <button type="button" class="btn btn-quiet" :disabled="busy" @click="decline">Ich habe keinen</button>
      </div>
      <p class="muted">Die Frage kommt nur ein paar Mal, wenn du die Seite öffnest. Danach lässt sich kein Code mehr nachtragen.</p>
    </form>
  </BaseDialog>
</template>

<style scoped>
form { display: grid; gap: 14px; max-width: 520px; padding: 16px; }
p { margin: 0; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { max-width: 280px; padding: 9px 10px; font-size: 16px; }
.error { padding: 8px 10px; background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); color: #fff; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
