<script setup lang="ts">
import { signIn } from './forum'

defineProps<{ problem: { status: number; text: string } }>()
defineEmits<{ retry: [] }>()
</script>

<template>
  <div class="sheet problem">
    <h1>{{ problem.status === 404 ? 'Nicht gefunden' : problem.status === 401 ? 'Nur mit Anmeldung' : problem.status === 403 ? 'Kein Zutritt' : 'Keine Verbindung' }}</h1>
    <p class="muted">{{ problem.text }}</p>
    <div class="actions">
      <button v-if="problem.status === 401" class="btn btn-primary" @click="signIn">Mit Spielkonto anmelden</button>
      <button v-else-if="problem.status === 0 || problem.status >= 500" class="btn btn-primary" @click="$emit('retry')">Erneut versuchen</button>
      <a v-if="problem.status === 404" class="btn" href="/">Zur Übersicht</a>
    </div>
  </div>
</template>

<style scoped>
.problem { display: grid; justify-items: center; gap: 12px; padding: 48px 20px; text-align: center; }
h1 { font-size: 24px; }
</style>
