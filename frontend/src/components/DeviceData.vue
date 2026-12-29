<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { allowDevice, deviceData, loadDevices } from '@/lib/device'
import DeviceList from './DeviceList.vue'
import SettingSwitch from './SettingSwitch.vue'

/** Erlaubnis für technische Daten und alles, was gerade gespeichert ist. */
const game = useGame()
const busy = ref(false)
const redraw = ref(0)
const state = computed(() => deviceData.state)
onMounted(() => loadDevices(game.me!.id).catch(() => undefined))

async function change(allowed: boolean) {
  busy.value = true
  const done = await game.attempt(async () => { await allowDevice(game.me!.id, allowed); return true })
  busy.value = false
  redraw.value++
  if (done && !allowed) game.toast('Die technischen Daten sind gelöscht', 'success')
}
</script>

<template>
  <section v-if="state && (state.available || state.allowed)" class="devices">
    <h3>Technische Daten</h3>
    <SettingSwitch
      :key="redraw" :on="!!state.allowed" :disabled="busy" label="Technische Daten meiner Geräte speichern"
      hint="Grafikkarte, Prozessorkerne, Arbeitsspeicher und Ähnliches. Damit machen wir das Spiel auf Geräten wie deinem schneller. Unser Team kann sie bei deinem Konto sehen. Freiwillig, gilt für alle deine Geräte. Schaltest du es aus, löschen wir alles sofort. Bist du jünger als 16, frag vorher deine Eltern." @change="change"
    />
    <p v-if="state.allowed && !state.personal" class="note">
      Du hast zugestimmt, bevor unser Team die Daten auch bei deinem Konto sehen konnte. Bis du das erlaubst, sieht es nur Zahlen über alle Geräte zusammen.
      <button class="btn btn-small" :disabled="busy" @click="change(true)">Auch beim Konto erlauben</button>
    </p>
    <details v-if="state.devices.length">
      <summary>{{ state.devices.length === 1 ? 'Ein Gerät gespeichert' : `${state.devices.length} Geräte gespeichert` }}</summary>
      <DeviceList :devices="state.devices" />
    </details>
  </section>
</template>

<style scoped>
.devices { display: grid; gap: 4px; border-top: 1px solid var(--line); margin: 0 16px; padding: 14px 0 16px; }
h3 { margin: 0; }
.note { margin: 0; }
.note .btn { margin-left: 6px; }
summary { padding: 6px 0; cursor: pointer; }
</style>
