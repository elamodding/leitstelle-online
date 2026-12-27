<script setup lang="ts">
import { toLocalInput } from '../dates'

/** Übliche Zeiträume ab jetzt für ein Feld vom Typ `datetime-local`. */
const until = defineModel<string>({ required: true })
withDefaults(defineProps<{ hours?: number[] }>(), { hours: () => [1, 24, 72, 168, 720] })
const HOUR = 3_600_000
const name = (hours: number) => (hours < 24 ? `${hours} Std.` : hours === 24 ? '1 Tag' : `${hours / 24} Tage`)
const at = (hours: number) => toLocalInput(new Date(Date.now() + hours * HOUR).toISOString())
</script>

<template>
  <span class="actions" role="group" aria-label="Zeitraum ab jetzt">
    <button v-for="h in hours" :key="h" type="button" class="btn btn-small" :aria-pressed="until === at(h)" @click="until = at(h)">{{ name(h) }}</button>
  </span>
</template>
