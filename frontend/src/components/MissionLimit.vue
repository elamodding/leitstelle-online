<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { openLimit, openLimits } from '@/lib/tempo'
import { useMissionList } from '@/missionList'

/** Eigenes Einsatzlimit, dazu wie viele gerade offen sind. Jede Auswahl gilt sofort. */
const game = useGame()
const list = useMissionList()
const busy = ref(false)
const chosen = computed(() => game.me?.tempo.maxOpen ?? 0)
const full = computed(() => game.maxMissions > 0 && list.ownCount >= openLimit(game.maxMissions, chosen.value))

async function change(event: Event) {
  const select = event.target as HTMLSelectElement
  busy.value = true
  await game.setTempo({ maxOpen: Number(select.value) })
  busy.value = false
  // Hat der Server abgelehnt, zeigt das Feld wieder, was gilt.
  select.value = String(chosen.value)
}
</script>

<template>
  <div>
    <label class="line">
      <span>Einsatzlimit</span>
      <select class="input" :value="chosen" :disabled="busy || !!viewedPlayer" @change="change">
        <option :value="0">Alle, die deine Wachen schaffen ({{ game.maxMissions }})</option>
        <option v-for="n in openLimits(game.maxMissions, chosen)" :key="n" :value="n">Höchstens {{ n }}</option>
      </select>
    </label>
    <p v-if="full || list.extraCount" class="muted">
      <template v-if="full">Limit erreicht. Neue Einsätze kommen, sobald einer fertig ist. </template>
      <template v-if="list.extraCount">Dazu {{ list.extraCount === 1 ? 'kommt 1 Einsatz, der' : `kommen ${list.extraCount} Einsätze, die` }} nicht {{ list.extraCount === 1 ? 'mitzählt' : 'mitzählen' }}, etwa Absicherungen oder Extras vom Team.</template>
    </p>
  </div>
</template>

<style scoped>
.line { display: flex; align-items: center; gap: 10px; font-size: 14px; font-weight: 600; }
.input { flex: 1; min-width: 0; padding: 5px 8px; font-weight: 400; }
p { margin: 6px 0 0; font-size: 13px; }
</style>
