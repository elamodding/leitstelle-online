<script setup lang="ts">
import { computed } from 'vue'
import { useAdmin } from '../store'
import type { Permission } from '../types'

/** Formular, das ohne das Recht zum Ändern nur zu lesen ist: Alle Felder und Knöpfe darin sind dann aus, und oben steht warum. */
/** `quiet`: ohne den Satz, wenn er auf der Seite schon einmal steht. */
const props = defineProps<{ right: Permission; quiet?: boolean }>()
const admin = useAdmin()
const locked = computed(() => !admin.can(props.right))
</script>

<template>
  <p v-if="locked && !quiet" class="muted" role="note">Nur zum Ansehen. Zum Ändern fehlt dir das Recht.</p>
  <fieldset :disabled="locked"><slot /></fieldset>
</template>

<style scoped>
fieldset { display: contents; }
p { margin: 0; }
/* Ein gesperrtes Formular hält Klicks auf eine Karte nicht auf. */
fieldset:disabled :deep(.leaflet-container) { pointer-events: none; }
</style>
