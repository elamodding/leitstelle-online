<script setup lang="ts">
import type { CreatorReward } from '@/lib/types'
import GiftFields from '../boosters/GiftFields.vue'

/** Credits, Rangpunkte und Booster einer Belohnung. */
const reward = defineModel<CreatorReward>({ required: true })
const MAX_BOOSTERS = 10
</script>

<template>
  <div class="fields">
    <label class="field">Credits <input v-model.number="reward.credits" class="input" type="number" min="0" max="100000000" required /></label>
    <label class="field">Rangpunkte <input v-model.number="reward.points" class="input" type="number" min="0" max="100000000" required /></label>
  </div>
  <fieldset v-for="(_, i) in reward.boosters" :key="i">
    <legend>Booster {{ i + 1 }}</legend>
    <GiftFields v-model="reward.boosters[i]!" />
    <button type="button" class="btn btn-small" @click="reward.boosters.splice(i, 1)">Booster {{ i + 1 }} entfernen</button>
  </fieldset>
  <div class="actions"><button type="button" class="btn btn-small" :disabled="reward.boosters.length >= MAX_BOOSTERS" @click="reward.boosters.push({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })">Booster hinzufügen</button></div>
</template>

<style scoped>
fieldset { margin: 10px 0; padding: 8px 12px 12px; border: 1px solid var(--line); }
</style>
