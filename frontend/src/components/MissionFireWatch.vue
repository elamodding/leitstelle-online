<script setup lang="ts">
import { computed, ref } from 'vue'
import SettingSwitch from './SettingSwitch.vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { Mission } from '@/lib/types'

/** Nach einem größeren Brand bleibt auf Wunsch ein Löschfahrzeug als Brandwache vor Ort. */
const props = defineProps<{ mission: Mission }>()
const game = useGame()
const busy = ref(false)
const always = computed(() => !!game.me?.settings.fireWatch)
const on = computed(() => props.mission.fireWatch === 'ON' || (props.mission.fireWatch === 'DEFAULT' && always.value))

async function change(value: boolean) {
  busy.value = true
  await game.attempt(() => api.setFireWatch(props.mission.id, value))
  busy.value = false
}
</script>

<template>
  <section class="watch">
    <h3>Nach dem Brand</h3>
    <SettingSwitch :on="on" :disabled="busy" label="Brandwache stellen" hint="Ist das Feuer aus, bleibt dein kleinstes Löschfahrzeug noch eine Weile vor Ort und passt auf. Es bekommt dafür Credits. Ohne Brandwache musst du später manchmal zur Nachschau hin, und selten brennt es dann wieder." @change="change" />
    <SettingSwitch :on="always" label="Immer so machen" hint="Gilt für alle größeren Brände, bei denen du nichts anderes einstellst." @change="game.changeSettings({ fireWatch: $event })" />
  </section>
</template>

<style scoped>
h3 { font-size: 20px; }
</style>
