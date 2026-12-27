<script setup lang="ts">
import { ref } from 'vue'
import BuildWindow from './BuildWindow.vue'

const open = ref(false)
/** Bleibt gemerkt, damit man mehrere Bauplätze nacheinander vormerken kann. */
const planning = ref(false)
</script>

<template>
  <button class="btn btn-small btn-primary" data-guide="build-menu" aria-haspopup="dialog" title="Neues Gebäude bauen" @click="open = true">Bauen</button>
  <!-- Der Knopf sitzt im Kopf eines Fensters, das sich dort greifen lässt. Der Dialog gehört nicht dazu. -->
  <Teleport v-if="open" to="body"><BuildWindow v-model:planning="planning" @close="open = false" /></Teleport>
</template>
