<script setup lang="ts">
import { KIND_EFFECT, KIND_NAME, KINDS } from '@/lib/rewards'
import type { Gift } from '@/lib/types'

/** Art, Reichweite, Stärke und Dauer eines Boosters. */
const gift = defineModel<Gift>({ required: true })
</script>

<template>
  <div class="fields">
    <label class="field">Art
      <select v-model="gift.kind" class="input"><option v-for="kind in KINDS" :key="kind" :value="kind">{{ KIND_NAME[kind] }}</option></select>
    </label>
    <label class="field">Wirkt für
      <select v-model="gift.scope" class="input">
        <option value="PLAYER">nur den Spieler</option>
        <option value="ALLIANCE">seinen Verbund</option>
      </select>
    </label>
    <label class="field">Stärke, 2 = doppelt <input v-model.number="gift.factor" class="input" type="number" min="1.1" max="10" step="0.1" required /></label>
    <label class="field">Dauer in Minuten <input v-model.number="gift.minutes" class="input" type="number" min="1" max="10080" required /></label>
    <p class="muted full">{{ gift.scope === 'ALLIANCE' ? 'Verbandsbooster' : 'Einzelspielerbooster' }}. {{ KIND_EFFECT[gift.kind] }}</p>
  </div>
</template>
