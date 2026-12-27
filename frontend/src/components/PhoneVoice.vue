<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { germanVoices, online, toggleOnline } from '@/telephone'
import UiIcon from './UiIcon.vue'

/** Schalter für die Stimmen am Telefon, mit einem Hinweis, wenn der Browser keine deutsche Stimme hat. */
const props = defineProps<{ /** In den Einstellungen: ohne Schalter, dafür immer mit der Wahl der Onlinestimmen */ settings?: boolean }>()
const game = useGame()
const found = ref<{ local: number; online: number }>()
onMounted(async () => {
  if (game.has('phoneVoice')) found.value = await germanVoices()
})
</script>

<template>
  <div v-if="game.has('phoneVoice')" class="voice">
    <button v-if="!props.settings" type="button" class="btn btn-small" :aria-pressed="game.phoneVoice" @click="game.togglePhoneVoice"><UiIcon :name="game.phoneVoice ? 'sound' : 'mute'" /> {{ game.phoneVoice ? 'Stimmen an' : 'Stimmen aus' }}</button>
    <template v-if="game.phoneVoice && found && !game.has('realVoices')">
      <label v-if="found.online && (props.settings || !found.local)" class="check"><input type="checkbox" :checked="online" @change="toggleOnline" /><span>Onlinestimmen des Browsers nutzen <small class="muted">Sie klingen oft echter. Der Browser schickt den Text dafür an seinen Hersteller.</small></span></label>
      <small v-if="!found.local && !(found.online && online)" class="muted">{{ found.online ? 'Auf diesem Gerät ist keine deutsche Stimme installiert.' : 'Dein Browser hat keine deutsche Stimme, deshalb bleibt es beim Text.' }}</small>
    </template>
  </div>
</template>

<style scoped>
.voice { display: grid; justify-items: start; gap: 6px; margin: 10px 0; }
</style>
