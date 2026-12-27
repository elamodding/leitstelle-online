<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { conversationOf, lineKey } from '@/lib/callLines'
import type { CrewCall, Mission } from '@/lib/types'
import { reading, silenceCall } from '@/speech'
import { hangUp, talking } from '@/telephone'
import UiIcon from './UiIcon.vue'

/** Einen Satz am Telefon noch einmal hören. Während er gesprochen wird, bricht derselbe Knopf ab. */
const props = defineProps<{ mission?: Mission; crew?: CrewCall; at: number; text: string }>()
const game = useGame()
const key = computed(() => lineKey(props.crew ? 'crew' : 'call', (props.crew ?? props.mission)!.id, props.at))
const active = computed(() => talking.value === key.value || reading.value === key.value)
function press() {
  if (active.value) {
    hangUp()
    silenceCall(conversationOf(key.value))
  } else if (props.crew) {
    game.readyToTalk()
    void game.hearCrew(props.crew, props.at)
  } else game.hearCaller(props.mission!, props.at)
}
</script>

<template>
  <button v-if="game.phoneVoice && game.has('phoneVoice')" type="button" class="btn btn-small listen" :class="{ active }" :aria-label="`${active ? 'Abbrechen' : 'Noch einmal hören'}: ${text}`" :title="active ? 'Abbrechen' : 'Noch einmal hören'" @click="press">
    <UiIcon :name="active ? 'mute' : 'sound'" />
  </button>
</template>

<style scoped>
.listen { padding: 0 6px; margin-left: 4px; vertical-align: middle; }
.listen.active { border-color: var(--brand-red); color: #fff; }
</style>
