<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDateTime, formatDuration, formatNumber } from '@/lib/format'
import { claimText, giftName, giftText, isOpen, isRunning, KIND_EFFECT, minutesText, scopeName, stacks } from '@/lib/rewards'
import type { Booster, RewardClaim } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const rewards = computed(() => game.world.rewards)
const daily = computed(() => rewards.value.daily)
const stock = computed(() => stacks(rewards.value.boosters))
const left = (iso: string) => formatDuration((new Date(iso).getTime() - game.now) / 1000)
/** Ein Verbandsbooster braucht einen Verbund. */
const homeless = (booster: Booster) => booster.scope === 'ALLIANCE' && !game.alliance

async function claim(action: () => Promise<RewardClaim>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  if (!result) return
  game.setRewards(result.rewards)
  game.toast(`Belohnung erhalten: ${claimText(result)}`, 'success')
}
async function use(booster: Booster) {
  busy.value = true
  const result = await game.attempt(() => api.useBooster(booster.id))
  busy.value = false
  if (!result) return
  game.setRewards(result)
  const started = result.active.find((b) => b.id === booster.id)
  // Die eigene Uhr kann der des Servers kurz hinterherhinken.
  game.toast(started && !isRunning(started, game.serverNow() + 3000)
    ? `Eingereiht: ${giftName(booster)} beginnt nach dem laufenden Booster` : `Booster läuft: ${giftName(booster)}`, 'success')
}
</script>

<template>
  <BaseDialog title="Belohnungen und Booster" @close="emit('close')">
    <section v-if="daily.enabled">
      <header>
        <h3>Tägliche Belohnung</h3>
        <span class="muted">{{ daily.streak ? `${daily.streak} ${daily.streak === 1 ? 'Tag' : 'Tage'} in Folge` : 'Hol sie jeden Tag ab, dann wird sie größer.' }}</span>
      </header>
      <ol class="days">
        <li
          v-for="(credits, i) in daily.credits" :key="i"
          :class="{ done: i + 1 < daily.day || (daily.claimed && i + 1 === daily.day), today: !daily.claimed && i + 1 === daily.day }"
          :aria-current="i + 1 === daily.day ? 'date' : undefined"
        >
          <span>Tag {{ i + 1 }}</span>
          <strong>{{ formatNumber(credits) }}</strong>
          <small>{{ i + 1 < daily.day || (daily.claimed && i + 1 === daily.day) ? 'abgeholt' : i === 6 && rewards.boostersEnabled ? '+ Booster' : 'Credits' }}</small>
        </li>
      </ol>
      <div class="row">
        <button v-if="!daily.claimed" class="btn btn-primary" :disabled="busy || !!viewedPlayer" @click="claim(api.claimDaily)">Tag {{ daily.day }} abholen</button>
        <span v-else>Die nächste gibt es in {{ left(daily.nextAt) }}</span>
        <span class="muted">{{ rewards.boostersEnabled ? 'Am siebten Tag in Folge kommt ein zufälliger Booster dazu. ' : '' }}Lässt du einen Tag aus, geht es wieder bei Tag 1 los.</span>
      </div>
    </section>

    <section v-for="{ reward, claimed } in rewards.specials.filter((s) => new Date(s.reward.endAt).getTime() > game.now)" :key="reward.id" class="bonus">
      <header>
        <h3>{{ reward.title }}</h3>
        <span class="muted">{{ isOpen(reward, game.now) ? `noch ${left(reward.endAt)}` : `ab ${formatDateTime(reward.startAt)} Uhr` }}</span>
      </header>
      <p v-if="reward.text" class="text">{{ reward.text }}</p>
      <ul>
        <li v-if="reward.credits">{{ formatNumber(reward.credits) }} Credits</li>
        <li v-for="(gift, i) in reward.boosters" :key="i">{{ giftText(gift) }}</li>
      </ul>
      <div class="row">
        <span v-if="claimed" class="muted">✓ Abgeholt</span>
        <button v-else class="btn btn-primary" :disabled="busy || !!viewedPlayer || !isOpen(reward, game.now)" @click="claim(() => api.claimSpecial(reward.id))">Abholen</button>
        <span v-if="!claimed" class="muted">Nur von {{ formatDateTime(reward.startAt) }} bis {{ formatDateTime(reward.endAt) }} Uhr.</span>
      </div>
    </section>

    <section v-if="rewards.boostersEnabled && rewards.active.length">
      <h3>Läuft gerade</h3>
      <ul class="boosters">
        <li v-for="b in rewards.active.filter((a) => new Date(a.endsAt!).getTime() > game.now)" :key="b.id" :class="{ running: isRunning(b, game.now) }">
          <div>
            <strong>{{ giftName(b) }}</strong>
            <small class="muted">{{ b.scope === 'ALLIANCE' ? `Verbandsbooster von ${b.owner}` : 'Einzelspielerbooster' }}</small>
          </div>
          <span>{{ isRunning(b, game.now) ? `noch ${left(b.endsAt!)}` : `beginnt in ${left(b.startsAt!)}` }}</span>
        </li>
      </ul>
    </section>

    <section v-if="rewards.boostersEnabled">
      <h3>Deine Booster</h3>
      <ul v-if="stock.length" class="boosters">
        <li v-for="{ first, count } in stock" :key="first.id">
          <div>
            <strong>{{ giftName(first) }}</strong><span v-if="count > 1" class="count">{{ count }} Stück</span>
            <small class="muted">{{ scopeName(first) }}, {{ minutesText(first.minutes) }}{{ first.scope === 'ALLIANCE' ? ', wirkt für alle Mitglieder' : '' }}</small>
            <small class="muted">{{ KIND_EFFECT[first.kind] }}</small>
          </div>
          <button class="btn btn-small" :disabled="busy || !!viewedPlayer || homeless(first)" :aria-label="`${giftName(first)} einsetzen`" @click="use(first)">Einsetzen</button>
          <small v-if="homeless(first)" class="note">Dafür brauchst du einen Verbund.</small>
        </li>
      </ul>
      <p v-else class="muted">Du hast gerade keinen. Booster gibt es am siebten Tag in Folge, bei Aktionen und vom Team.</p>
      <p class="muted">Du entscheidest, wann ein Booster startet. Gleiche laufen nacheinander. Wirken dein eigener und einer des Verbunds zugleich, zählt der stärkere.</p>
    </section>
  </BaseDialog>
</template>

<style scoped>
section { padding: 14px; border-bottom: 1px solid var(--line); }
section:last-child { border-bottom: 0; }
.bonus { border-left: 3px solid var(--brand-red); }
header { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 12px; margin-bottom: 8px; }
h3 { margin-right: auto; font-size: 16px; }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
.bonus ul { margin: 6px 0; padding-left: 20px; }
.days { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); gap: 6px; margin: 0; padding: 0; list-style: none; }
.days li { display: grid; justify-items: center; gap: 2px; padding: 9px 2px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.days span, .days small { color: var(--text-muted); font-size: 12px; }
.days strong { font: 700 17px var(--font-head); font-variant-numeric: tabular-nums; }
.days .today { border-color: var(--brand-red); box-shadow: inset 0 0 0 1px var(--brand-red); }
.days .done { opacity: 0.55; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; margin-top: 10px; }
.boosters { display: grid; gap: 6px; margin: 8px 0; padding: 0; list-style: none; }
.boosters li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 14px; padding: 9px 12px; background: var(--surface-2); border-left: 3px solid var(--line); }
.boosters li div { flex: 1 1 200px; }
.boosters .running { border-left-color: #40c057; }
.boosters small { display: block; }
.count { margin-left: 8px; }
.note { flex-basis: 100%; color: var(--fms-3); }
@media (max-width: 560px) { .days { grid-template-columns: repeat(4, minmax(0, 1fr)); } }
</style>
