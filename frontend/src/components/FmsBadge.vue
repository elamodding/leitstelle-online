<script setup lang="ts">
import { ref, watch } from 'vue'

const LABELS: Record<number, string> = {
  1: 'Einsatzbereit über Funk',
  2: 'Einsatzbereit am Standort',
  3: 'Anfahrt',
  4: 'Am Einsatzort',
  5: 'Sprechwunsch',
  6: 'Nicht einsatzbereit',
  7: 'Patient aufgenommen',
  8: 'Am Transportziel',
}
const props = defineProps<{ status: number }>()
/** Erst nach einem Wechsel, sonst drehten sich beim Laden alle auf einmal. */
const turned = ref(false)
watch(() => props.status, () => (turned.value = true))
</script>

<template>
  <span class="fms" :class="{ dark: status === 3 || status === 4 }" :style="{ background: `var(--fms-${status})` }" :title="LABELS[status]">
    <span :key="status" :class="{ turn: turned }" aria-hidden="true">{{ status }}</span><span class="sr">Status {{ status }}: {{ LABELS[status] }}</span>
  </span>
</template>

<style scoped>
.fms { display: inline-grid; place-items: center; min-width: 20px; height: 20px; border-radius: var(--radius); border: 1px solid rgb(255 255 255 / 25%); color: #fff; font-weight: 600; font-size: 12px; overflow: hidden; transition: background-color var(--calm); }
/* Wie an einer Anzeigetafel kommt die neue Ziffer von unten. Nur mit CSS: Ein Übergang von Vue ließe den Browser bei jeder Statusmeldung die ganze Seite neu berechnen. */
.turn { animation: turn 0.2s ease-out; }
@keyframes turn { from { transform: translateY(9px); opacity: 0; } }
.dark { color: #111; }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
</style>
