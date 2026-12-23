<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { canClaim, eventEffects } from '@/lib/events'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { PlayerEvent } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)

async function claim(entry: PlayerEvent) {
  busy.value = true
  const events = await game.attempt(() => api.claimReward(entry.event.id))
  busy.value = false
  if (!events) return
  game.apply({ type: 'events.updated', at: '', data: events })
  game.toast(`Belohnung erhalten: ${formatNumber(entry.event.rewardCredits)} Credits`, 'success')
}

const period = ({ event, running }: PlayerEvent) =>
  running ? `läuft bis ${formatDateTime(event.endAt)} Uhr`
    : new Date(event.startAt).getTime() > game.now ? `beginnt am ${formatDateTime(event.startAt)} Uhr` : 'beendet'
</script>

<template>
  <BaseDialog title="Events" @close="emit('close')">
    <article v-for="entry in game.world.events" :key="entry.event.id" :class="{ running: entry.running }">
      <header>
        <h3>{{ entry.event.name }}</h3>
        <span class="muted">{{ period(entry) }}</span>
      </header>
      <p v-if="entry.event.description" class="text">{{ entry.event.description }}</p>
      <ul>
        <li v-for="effect in eventEffects(entry.event)" :key="effect">{{ effect }}</li>
      </ul>
      <div v-if="entry.event.goal" class="reward">
        <progress :max="entry.event.goal" :value="Math.min(entry.missions, entry.event.goal)" :aria-label="`Fortschritt ${entry.event.name}`" />
        <span>{{ formatNumber(Math.min(entry.missions, entry.event.goal)) }} von {{ formatNumber(entry.event.goal) }} Einsätzen</span>
        <span v-if="entry.claimed" class="muted">✓ Belohnung abgeholt</span>
        <button v-else class="btn btn-primary btn-small" :disabled="busy || !canClaim(entry)" @click="claim(entry)">Belohnung abholen</button>
      </div>
    </article>
    <p v-if="!game.world.events.length" class="empty">Zurzeit gibt es kein Event.</p>
  </BaseDialog>
</template>

<style scoped>
article { padding: 12px 14px; border-bottom: 1px solid var(--line); border-left: 3px solid transparent; }
.running { border-left-color: #40c057; }
header { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 12px; margin-bottom: 6px; }
h3 { margin-right: auto; font-size: 15px; }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
ul { margin: 6px 0; padding-left: 20px; }
.reward { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; margin-top: 8px; }
progress { width: 160px; accent-color: #40c057; }
</style>
