<script setup lang="ts">
import { computed } from 'vue'
import type { Tag } from './types'

/** `moderates`: darf auch die Markierungen des Teams vergeben. */
const props = defineProps<{ tags: Tag[]; moderates: boolean; required?: boolean }>()
const chosen = defineModel<number[]>({ required: true })
const MOST = 5
const open = computed(() => props.tags.filter((t) => props.moderates || !t.team))
const toggle = (id: number) => { chosen.value = chosen.value.includes(id) ? chosen.value.filter((x) => x !== id) : [...chosen.value, id] }
</script>

<template>
  <fieldset v-if="open.length" class="pick">
    <legend>Markierungen <span class="muted">{{ required ? 'mindestens eine' : 'wenn du magst' }}, höchstens {{ MOST }}</span></legend>
    <div class="chips">
      <button v-for="t in open" :key="t.id" type="button" class="chip" :aria-pressed="chosen.includes(t.id)" :disabled="!chosen.includes(t.id) && chosen.length >= MOST" @click="toggle(t.id)">
        <span v-if="t.emoji" aria-hidden="true">{{ t.emoji }}</span>{{ t.name }}<small v-if="t.team">Team</small>
      </button>
    </div>
  </fieldset>
</template>

<style scoped>
.pick { margin: 0; padding: 0; border: 0; }
legend { margin-bottom: 6px; padding: 0; }
legend .muted { font-size: 13px; }
small { opacity: .75; font-size: 11px; }
</style>
