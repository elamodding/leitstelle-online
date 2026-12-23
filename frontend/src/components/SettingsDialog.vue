<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import BaseDialog from './BaseDialog.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const scheme = ref(game.me?.settings.callsignScheme ?? '')
const allianceRadio = ref(game.me?.settings.allianceRadio ?? true)
const emergencyCalls = ref(game.me?.settings.emergencyCalls ?? true)
const busy = ref(false)

async function save() {
  const settings = game.me?.settings
  if (!settings) return
  const radioChanged = allianceRadio.value !== settings.allianceRadio
  busy.value = true
  const profile = await game.attempt(async () => {
    // Der Funk braucht danach einen neuen Stand, das übernimmt der Schalter im Spiel.
    if (radioChanged) await game.toggleAllianceRadio()
    return api.saveSettings({ ...settings, allianceRadio: allianceRadio.value, emergencyCalls: emergencyCalls.value, callsignScheme: scheme.value })
  })
  busy.value = false
  if (!profile) return
  game.apply({ type: 'me.updated', at: '', data: profile })
  game.toast('Einstellungen gespeichert', 'success')
  emit('close')
}
</script>

<template>
  <BaseDialog title="Einstellungen" @close="emit('close')">
    <form id="settings" class="form" @submit.prevent="save">
      <label>Funkrufnamen für neue Fahrzeuge
        <select v-model="scheme" class="input">
          <option value="">Nach dem Bundesland der Wache</option>
          <option v-for="s in game.world.callsignSchemes" :key="s.key" :value="s.key">{{ s.name }}</option>
        </select>
        <small class="muted">Vorhandene Fahrzeuge behalten ihren Namen. In den Fahrzeugdetails kannst du jeden Namen ändern.</small>
      </label>
      <label class="check"><input v-model="allianceRadio" type="checkbox" /> Funk der Verbundsmitglieder mithören</label>
      <label v-if="game.has('emergencyCalls')" class="check"><input v-model="emergencyCalls" type="checkbox" /> Notrufe selbst abfragen und einstufen</label>
      <label class="check"><input type="checkbox" :checked="game.sound" @change="game.toggleSound" /> Ton bei neuen Einsätzen (nur auf diesem Gerät)</label>
      <label class="check"><input type="checkbox" :checked="game.chatSound" @change="game.toggleChatSound" /> Ton bei neuen Chatnachrichten (nur auf diesem Gerät)</label>
    </form>
    <template #footer><button class="btn btn-primary" form="settings" :disabled="busy">Speichern</button></template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 16px; }
label { display: grid; gap: 5px; }
.check { display: flex; align-items: center; gap: 8px; }
</style>
