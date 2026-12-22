<script setup lang="ts">
const LABELS: Record<number, string> = {
  1: 'Einsatzbereit über Funk',
  2: 'Einsatzbereit auf Wache',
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
    <span aria-hidden="true">{{ status }}</span><span class="sr">Status {{ status }}: {{ LABELS[status] }}</span>
  </span>
</template>

<style scoped>
.fms { display: inline-grid; place-items: center; min-width: 20px; height: 20px; border-radius: 3px; border: 1px solid rgb(255 255 255 / 25%); color: #fff; font-weight: 600; font-size: 12px; }
.dark { color: #111; }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
</style>
