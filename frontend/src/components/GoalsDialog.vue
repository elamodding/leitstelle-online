<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import type { GoalView } from '@/lib/goals'
import BaseDialog from './BaseDialog.vue'
import GoalProgress from './GoalProgress.vue'

/** Alle Ziele auf einen Blick: Was geschafft ist, was dran ist und was noch kommt. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const guide = useGuide()
const reached = computed(() => guide.goals.filter((g) => g.reached).length)

function go(goal: GoalView) {
  emit('close')
  if (goal.lesson) guide.start(goal.lesson)
  else if (goal.open) game.dialog = { kind: goal.open.kind, tab: goal.open.tab }
}
function hide() {
  emit('close')
  void guide.dismiss()
}
</script>

<template>
  <BaseDialog title="Deine Ziele" @close="emit('close')">
    <p class="lead">{{ reached }} von {{ guide.goals.length }} geschafft. Die Reihenfolge ist ein Vorschlag, du kannst jederzeit etwas anderes machen.</p>
    <ol>
      <li v-for="goal in guide.goals" :key="goal.key" :class="{ reached: goal.reached, now: goal.key === guide.next?.key }">
        <span class="mark" aria-hidden="true">{{ goal.reached ? '✓' : '' }}</span>
        <div>
          <strong>{{ goal.title }}</strong><span v-if="goal.reached" class="sr"> geschafft</span>
          <template v-if="!goal.reached">
            <p>{{ goal.text }}</p>
            <GoalProgress :price="goal.price" />
          </template>
        </div>
        <span v-if="!goal.reached" class="buttons">
          <button class="btn btn-small" :class="{ 'btn-primary': goal.key === guide.next?.key }" @click="go(goal)">{{ goal.open?.label ?? 'Zeig es mir' }}</button>
          <button v-if="!goal.skipped" class="btn btn-small btn-quiet" @click="guide.skip(goal.key)">Überspringen</button>
          <small v-else class="muted">übersprungen</small>
        </span>
      </li>
    </ol>
    <template #footer>
      <button class="btn" @click="game.dialog = { kind: 'tour' }">Alle Lektionen</button>
      <button v-if="game.me?.settings.learning" class="btn btn-quiet" @click="hide">Ziele nicht mehr anzeigen</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.lead { padding: 14px 16px; }
ol { margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 26px minmax(0, 1fr) auto; align-items: center; gap: 4px 12px; padding: 11px 16px; border-top: 1px solid var(--line); }
.now { background: var(--surface-2); }
.mark { display: grid; place-items: center; width: 24px; height: 24px; border: 2px solid var(--border); color: #fff; font-weight: 600; }
.reached .mark { background: var(--mission-working); border-color: var(--mission-working); }
.now .mark { border-color: var(--accent); }
strong { color: #fff; font-size: 16px; }
.reached strong { color: var(--text-muted); font-weight: 400; }
.money { margin-top: 5px; max-width: 320px; }
.buttons { display: grid; justify-items: end; gap: 4px; }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
@media (max-width: 520px) { li { grid-template-columns: 26px minmax(0, 1fr); } .buttons { grid-column: 2; display: flex; } }
</style>
