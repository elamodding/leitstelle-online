<script setup lang="ts">
import { shallowRef, watch } from 'vue'
import { useGame } from '@/game'
import MissionCard from './MissionCard.vue'

/**
 * Ein Platz in der Einsatzliste. Die Karte darin holt ihren Einsatz selbst: So ändert eine Meldung nur sie, und die Liste vermisst nicht
 * jedes Mal alle anderen, ob sie verrutscht sind.
 */
const props = defineProps<{ id: number }>()
const game = useGame()
const found = () => game.missions.get(props.id)
const mission = shallowRef(found())
// Beim Ausblenden ist der Einsatz schon weg, zu sehen bleibt der letzte Stand.
watch(found, (now) => (mission.value = now ?? mission.value))
</script>

<template>
  <MissionCard v-if="mission" :mission="mission" />
</template>
