<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDateTime, formatDuration, formatNumber } from '@/lib/format'
import { claimText, giftText, isOpen } from '@/lib/rewards'
import type { RewardClaim } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import NewsletterBox from './NewsletterBox.vue'
import WeeklyCode from './WeeklyCode.vue'

defineProps<{ /** Wochencode, schon eingetragen */ code?: string }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const rewards = computed(() => game.world.rewards)
const daily = computed(() => rewards.value.daily)
const left = (iso: string) => formatDuration((new Date(iso).getTime() - game.now) / 1000)

async function claim(action: () => Promise<RewardClaim>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  if (!result) return
  game.setRewards(result.rewards)
  game.toast(`Belohnung erhalten: ${claimText(result)}${result.boosters.length && result.rewards.boostersEnabled ? '. Einlösen kannst du unter „Belohnungen“ → „Booster“' : ''}`, 'success')
}
</script>

<template>
  <BaseDialog title="Belohnungen" @close="emit('close')">
    <WeeklyCode :brought="code" />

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

    <NewsletterBox offer />

    <section v-if="rewards.boostersEnabled" class="row">
      <span>{{ rewards.boosters.length ? `Du hast ${rewards.boosters.length} Booster gesammelt.` : 'Booster, die du bekommst, sammeln sich unter „Belohnungen“ → „Booster“.' }}</span>
      <button class="btn" @click="game.dialog = { kind: 'boosters' }">Zu deinen Boostern</button>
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
@media (max-width: 560px) { .days { grid-template-columns: repeat(4, minmax(0, 1fr)); } }
</style>
