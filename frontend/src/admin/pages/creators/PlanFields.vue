<script setup lang="ts">
import { computed, toRaw } from 'vue'
import { isEmpty, peopleText, randomPlan, rewardText, weakStages } from '@/creator'
import type { CreatorPlan } from '@/lib/types'
import RewardFields from './RewardFields.vue'

/** Belohnung für das Eingeben und die Stufen des Creators. */
const plan = defineModel<CreatorPlan>({ required: true })
const MAX_STAGES = 30
const weak = computed(() => weakStages(plan.value))
function roll() {
  plan.value = randomPlan(plan.value.stages.map((s) => s.count))
}
function add() {
  const last = Math.max(0, ...plan.value.stages.map((s) => s.count))
  plan.value.stages.push({ count: last ? last * 2 : 1, reward: { credits: 0, points: 0, boosters: [] } })
}
/** Eine Stufe behält ihre Kennung, sonst rutschte beim Entfernen eine andere in das offene Formular. Geordnet wird beim Speichern. */
const keys = new WeakMap<object, number>()
let next = 0
function keyOf(stage: CreatorPlan['stages'][number]) {
  const raw = toRaw(stage)
  if (!keys.has(raw)) keys.set(raw, next++)
  return keys.get(raw)
}
</script>

<template>
  <section class="box">
    <div class="page-head">
      <h2>Belohnungen</h2>
      <button type="button" class="btn" @click="roll">Alle zufällig füllen</button>
    </div>
    <p class="muted">Der Knopf würfelt die Belohnung für neue Spieler und alle Stufen neu aus, jede Stufe höher als die davor. Gespeichert wird erst unten, du kannst vorher alles anpassen.</p>
    <h3>Für jeden, der den Code eingibt</h3>
    <RewardFields v-model="plan.welcome" />
    <p v-if="isEmpty(plan.welcome)" role="alert">Für das Eingeben gibt es immer eine Belohnung. Trag mindestens etwas ein.</p>
  </section>
  <section class="box">
    <h2>Stufen des Creators</h2>
    <p v-if="weak.length" class="muted">Hinweis: Die Stufen mit {{ weak.join(', ') }} Registrierungen bringen nicht mehr Credits oder Punkte als die Stufe davor.</p>
    <details v-for="(stage, i) in plan.stages" :key="keyOf(stage)">
      <summary><b>{{ peopleText(stage.count || 0) }}</b> <span class="muted">{{ rewardText(stage.reward) || 'noch keine Belohnung' }}</span></summary>
      <div class="stage">
        <label class="field count">Ab so vielen Registrierungen <input v-model.number="stage.count" class="input" type="number" min="1" max="1000000" required /></label>
        <RewardFields v-model="stage.reward" />
        <button type="button" class="btn btn-small" :disabled="plan.stages.length < 2" @click="plan.stages.splice(i, 1)">Stufe entfernen</button>
      </div>
    </details>
    <div class="actions"><button type="button" class="btn" :disabled="plan.stages.length >= MAX_STAGES" @click="add">Stufe hinzufügen</button></div>
  </section>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
h3 { margin: 12px 0 8px; }
details { border-top: 1px solid var(--line); }
summary { padding: 10px 0; cursor: pointer; }
summary b { display: inline-block; min-width: 160px; }
.stage { padding: 4px 0 16px 18px; }
.count { max-width: 260px; margin-bottom: 10px; }
.stage > .btn { margin: 10px 8px 0 0; }
</style>
