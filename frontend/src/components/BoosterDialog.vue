<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDuration } from '@/lib/format'
import { giftName, isRunning, KIND_EFFECT, KIND_NAME, KINDS, minutesText, readyRewards, redeemState, scopeName, stacks } from '@/lib/rewards'
import type { Booster } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Alle gesammelten Booster nach Art. Hier löst der Spieler sie ein, wann er will. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
/** Dieser Booster wartet auf die Bestätigung. */
const asked = ref<number>()
const rewards = computed(() => game.world.rewards)
const active = computed(() => rewards.value.active.filter((b) => new Date(b.endsAt!).getTime() > game.now))
const kinds = computed(() => KINDS.map((kind) => {
  const own = rewards.value.boosters.filter((b) => b.kind === kind)
  return { kind, count: own.length, stock: stacks(own) }
}))
const ready = computed(() => readyRewards(rewards.value, game.now))
const left = (iso: string) => formatDuration((new Date(iso).getTime() - game.now) / 1000)
const share = (b: Booster) => {
  const [start, end] = [new Date(b.startsAt!).getTime(), new Date(b.endsAt!).getTime()]
  return `${Math.max(0, Math.min(100, (100 * (end - game.now)) / (end - start)))}%`
}
const state = (b: Booster) => redeemState(rewards.value, b, game.now, !!game.alliance)
const queued = (b: Booster) => {
  const { after } = state(b)
  return after ? `Beginnt erst in ${left(after)}, nach den gleichen, die schon laufen oder warten.` : `Läuft sofort los, ${minutesText(b.minutes)} lang.`
}

async function redeem(booster: Booster) {
  busy.value = true
  const result = await game.attempt(() => api.useBooster(booster.id))
  busy.value = false
  asked.value = undefined
  if (!result) return
  game.setRewards(result)
  const started = result.active.find((b) => b.id === booster.id)
  // Die eigene Uhr kann der des Servers kurz hinterherhinken.
  game.toast(started && !isRunning(started, game.serverNow() + 3000)
    ? `Eingereiht: ${giftName(booster)} beginnt nach dem laufenden Booster` : `Booster läuft: ${giftName(booster)}`, 'success')
}
</script>

<template>
  <BaseDialog title="Deine Booster" @close="emit('close')">
    <section v-if="active.length" aria-labelledby="running">
      <h3 id="running">Läuft gerade</h3>
      <ul>
        <li v-for="b in active" :key="b.id" :class="{ running: isRunning(b, game.now) }">
          <div>
            <strong>{{ giftName(b) }}</strong>
            <small class="muted">{{ b.scope === 'ALLIANCE' ? `Verbandsbooster von ${b.owner}` : 'Einzelspielerbooster' }}</small>
          </div>
          <span class="time">{{ isRunning(b, game.now) ? `noch ${left(b.endsAt!)}` : `beginnt in ${left(b.startsAt!)}` }}</span>
          <i v-if="isRunning(b, game.now)" class="bar" aria-hidden="true"><i :style="{ width: share(b) }" /></i>
        </li>
      </ul>
    </section>

    <section aria-labelledby="stock">
      <h3 id="stock">Gesammelt</h3>
      <p class="muted">Booster verfallen nicht. Löse sie ein, wann du sie brauchst.</p>
      <div v-for="{ kind, count, stock } in kinds" :key="kind" class="kind" :class="{ none: !count }">
        <header>
          <h4>{{ KIND_NAME[kind] }}</h4>
          <b :aria-label="`${count} gesammelt`">{{ count }}</b>
        </header>
        <small class="muted">{{ KIND_EFFECT[kind] }}</small>
        <ul v-if="stock.length">
          <li v-for="{ first, count: pieces, sources } in stock" :key="first.id">
            <div>
              <strong>{{ pieces }} × {{ giftName(first) }}, {{ minutesText(first.minutes) }}</strong>
              <small class="muted">{{ scopeName(first) }}{{ first.scope === 'ALLIANCE' ? ', wirkt für alle Mitglieder' : ', wirkt nur für dich' }} · {{ sources.join(', ') }}</small>
            </div>
            <template v-if="asked === first.id">
              <!-- „Doch nicht“ liegt da, wo eben „Einlösen“ war: Ein Doppelklick löst nichts ein. -->
              <button class="btn btn-small btn-primary" :disabled="busy || !!state(first).blocked" @click="redeem(first)">Jetzt einlösen</button>
              <button class="btn btn-small" :disabled="busy" @click="asked = undefined">Doch nicht</button>
              <small v-if="!state(first).blocked" class="note" role="status">{{ queued(first) }}</small>
            </template>
            <button
              v-else class="btn btn-small" :disabled="busy || !!viewedPlayer || !!state(first).blocked"
              :aria-label="`${giftName(first)} einlösen`" @click="asked = first.id"
            >Einlösen</button>
            <small v-if="state(first).blocked" class="note warn">{{ state(first).blocked }}</small>
          </li>
        </ul>
      </div>
    </section>

    <section aria-labelledby="more">
      <h3 id="more">So bekommst du Booster</h3>
      <p>{{ rewards.daily.enabled ? 'Hole sieben Tage in Folge deine tägliche Belohnung ab, am siebten ist ein zufälliger Booster dabei. Weitere' : 'Booster' }} gibt es bei Aktionen, Gewinnspielen und vom Team.</p>
      <p class="muted">Gleiche Booster laufen nacheinander. Wirken dein eigener und einer des Verbunds zugleich, zählt der stärkere.</p>
      <button v-if="rewards.daily.enabled || rewards.specials.length" class="btn" @click="game.dialog = { kind: 'rewards' }">{{ ready ? `Belohnungen abholen (${ready})` : 'Zu den Belohnungen' }}</button>
    </section>
  </BaseDialog>
</template>

<style scoped>
section { padding: 14px; border-bottom: 1px solid var(--line); }
section:last-child { border-bottom: 0; }
h3 { margin: 0; font-size: 16px; }
h4 { margin: 0; font-size: 15px; }
p { margin: 6px 0; }
section > .btn { margin-top: 6px; }
ul { display: grid; gap: 6px; margin: 8px 0 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; padding: 9px 12px; background: var(--surface-3); border-radius: var(--radius); }
li div { flex: 1 1 200px; min-width: 0; }
small { display: block; }
.kind { margin-top: 10px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--brand-red); border-radius: var(--radius); }
.kind.none { border-left-color: var(--line); }
.kind.none h4, .kind.none b { color: var(--text-muted); }
.kind header { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; }
.kind b { font: 700 22px/1 var(--font-head); font-variant-numeric: tabular-nums; }
.running { box-shadow: inset 3px 0 0 #40c057; }
.time { font-variant-numeric: tabular-nums; }
.bar { flex-basis: 100%; height: 4px; background: var(--line); border-radius: 2px; overflow: hidden; }
.bar i { display: block; height: 100%; background: #40c057; }
.note { flex-basis: 100%; }
.warn { color: var(--fms-3); }
</style>
