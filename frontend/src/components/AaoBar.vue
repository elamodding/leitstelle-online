<script setup lang="ts">
import { useGame } from '@/game'
import { describePreset, textOn } from '@/lib/aao'
import type { AaoPreset } from '@/lib/types'

/** Vorlagen im Einsatzfenster. Ein Klick ergänzt die Auswahl, alarmiert wird danach wie gewohnt. */
defineProps<{ disabled: boolean }>()
const emit = defineEmits<{ choose: [preset: AaoPreset] }>()
const game = useGame()
</script>

<template>
  <div v-if="game.aao.length" class="aao" role="group" aria-label="AAO-Vorlagen">
    <button
      v-for="preset in game.aao" :key="preset.id" type="button" class="btn btn-small" :disabled="disabled"
      :style="{ background: preset.color, color: textOn(preset.color) }"
      :title="describePreset(preset.items, game.vehicleRoles, game.vehicleTypes)" @click="emit('choose', preset)"
    >
      <kbd v-if="preset.hotkey">{{ preset.hotkey }}</kbd> {{ preset.name }}
    </button>
  </div>
</template>

<style scoped>
.aao { display: flex; flex-wrap: wrap; gap: 3px; margin-bottom: 6px; }
.btn:hover:not(:disabled) { filter: brightness(1.15); }
kbd { font: inherit; opacity: 0.8; }
</style>
