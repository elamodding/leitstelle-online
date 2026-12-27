<script setup lang="ts">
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
defineProps<{ status: number }>()
</script>

<template>
  <span class="fms" :class="{ dark: status === 3 || status === 4 }" :style="{ background: `var(--fms-${status})` }" :title="LABELS[status]">
    <Transition name="turn" mode="out-in"><span :key="status" aria-hidden="true">{{ status }}</span></Transition><span class="sr">Status {{ status }}: {{ LABELS[status] }}</span>
  </span>
</template>

<style scoped>
.fms { display: inline-grid; place-items: center; min-width: 20px; height: 20px; border-radius: var(--radius); border: 1px solid rgb(255 255 255 / 25%); color: #fff; font-weight: 600; font-size: 12px; overflow: hidden; transition: background-color var(--calm); }
/* Wie an einer Anzeigetafel: Die alte Ziffer geht nach oben, die neue kommt von unten. */
.turn-enter-active, .turn-leave-active { transition: transform 0.13s ease-in-out, opacity 0.13s; }
.turn-enter-from { transform: translateY(9px); opacity: 0; }
.turn-leave-to { transform: translateY(-9px); opacity: 0; }
.dark { color: #111; }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
</style>
