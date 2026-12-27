<script setup lang="ts">
import { ref } from 'vue'
import BuildWindow from './BuildWindow.vue'

const open = ref(false)
</script>

<template>
  <button class="btn btn-small btn-primary" data-guide="build-menu" aria-haspopup="dialog" title="Neues Gebäude bauen" @click="open = true">Bauen</button>
  <BuildWindow v-if="open" @close="open = false" />
</template>
