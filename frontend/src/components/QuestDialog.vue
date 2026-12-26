<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { formatDuration, formatNumber } from '@/lib/format'
import { bonusText, isReady, ordered, questReward, questText, roundName } from '@/lib/quests'
import { claimText } from '@/lib/rewards'
import type { QuestPeriod, QuestRound } from '@/lib/types'
import { useQuests } from '@/quests'
import BaseDialog from './BaseDialog.vue'
import HolidayFigure from './HolidayFigure.vue'
import OrgIcon from './OrgIcon.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const store = useQuests()
const busy = ref(false)
/** Ohne Wahl der erste: am Feiertag dessen Missionen, sonst die von heute. */
const period = ref<QuestPeriod>()
const round = computed(() => store.rounds.find((r) => r.period === period.value) ?? store.rounds[0])
const list = computed(() => (round.value ? ordered(round.value) : []))
const claimed = (r: QuestRound) => r.quests.filter((q) => q.claimed).length
const left = (r: QuestRound) => formatDuration(Math.max(0, (new Date(r.endsAt).getTime() - game.now) / 1000))
onMounted(store.load)
watch(() => store.available, (available) => available || emit('close'))

async function claim(id?: number) {
  busy.value = true
  const result = await store.claim(id)
  busy.value = false
  if (result) game.toast(`Belohnung erhalten: ${claimText(result)}`, 'success')
}
</script>

<template>
  <BaseDialog title="Missionen" @close="emit('close')">
    <p v-if="!store.rounds.length && store.failed" class="empty">Die Missionen lassen sich gerade nicht laden. <button class="btn btn-small" @click="store.load">Erneut versuchen</button></p>
    <p v-else-if="!store.rounds.length" class="empty">Missionen werden geladen …</p>
    <template v-else>
      <div class="tabs" role="group" aria-label="Zeitraum">
        <button v-for="r in store.rounds" :key="r.period" :aria-pressed="r === round" @click="period = r.period">
          <strong>{{ roundName(r) }}</strong>
          <span>{{ claimed(r) }} von {{ r.quests.length }}</span>
          <b v-if="r.quests.some(isReady)">{{ r.quests.filter(isReady).length }}</b>
        </button>
      </div>
      <section v-if="round">
        <header>
          <p>{{ round.holiday ? 'Noch' : 'Neue Missionen in' }} <strong>{{ left(round) }}</strong></p>
          <button v-if="store.ready > 1" class="btn btn-primary" :disabled="busy" @click="claim()">Alle {{ store.ready }} abholen</button>
        </header>
        <p v-if="round.quests.some((q) => q.quest.metric === 'CATCH' && q.progress < q.quest.target)" class="figures"><HolidayFigure :holiday="round.holiday!" :size="40" /> Tauchen beim Spielen von selbst auf. Klick sie an, bevor sie wieder verschwinden.</p>
        <ul>
          <li v-for="q in list" :key="q.id" :class="{ ready: isReady(q), claimed: q.claimed }">
            <span class="mark"><OrgIcon v-if="q.quest.org && !q.claimed" :org="q.quest.org" :size="22" /><span v-else aria-hidden="true">{{ q.claimed ? '✓' : '' }}</span></span>
            <div class="what">
              <strong>{{ questText(q.quest, round.holiday) }}</strong>
              <span class="reward">{{ questReward(q.quest) }}</span>
              <progress v-if="!q.claimed" :value="q.progress" :max="q.quest.target" :aria-label="questText(q.quest, round.holiday)" />
            </div>
            <button v-if="isReady(q)" class="btn btn-primary" :disabled="busy" :aria-label="`Abholen: ${questText(q.quest, round.holiday)}`" @click="claim(q.id)">Abholen</button>
            <span v-else class="count">{{ q.claimed ? 'abgeholt' : `${formatNumber(q.progress)} / ${formatNumber(q.quest.target)}` }}</span>
          </li>
        </ul>
        <footer v-if="bonusText(round.bonus)" :class="{ paid: round.bonusPaid }">
          <strong>{{ round.bonusPaid ? '✓ Alles geschafft' : `Alle ${round.quests.length} geschafft?` }}</strong>
          <span>{{ round.bonusPaid ? 'Bekommen:' : 'Dann gibt es dazu:' }} {{ bonusText(round.bonus) }}</span>
        </footer>
        <p class="muted">Was du geschafft, aber nicht abgeholt hast, wird am Ende automatisch gutgeschrieben.</p>
      </section>
    </template>
  </BaseDialog>
</template>

<style scoped>
.figures { display: flex; align-items: center; gap: 10px; margin: 4px 0 8px; }
.figures svg { flex: none; }
.empty { padding: 24px 14px; }
.tabs { display: grid; grid-auto-flow: column; grid-auto-columns: minmax(0, 1fr); border-bottom: 1px solid var(--line); }
.tabs button { position: relative; display: grid; gap: 2px; padding: 11px 6px 9px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); font-size: 13px; }
.tabs strong { font: 600 17px var(--font-head); }
.tabs button:hover { background: var(--surface-2); }
.tabs [aria-pressed='true'] { border-bottom-color: var(--brand-red); color: #fff; }
.tabs b { position: absolute; top: 6px; right: 8px; min-width: 18px; padding: 0 5px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 12px; line-height: 18px; }
section { padding: 12px 14px 14px; }
header { display: flex; align-items: center; justify-content: space-between; gap: 10px; min-height: 38px; }
header p { margin: 0; color: var(--text-muted); }
header strong { color: var(--text); font-variant-numeric: tabular-nums; }
ul { display: grid; gap: 6px; margin: 8px 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 26px minmax(0, 1fr) auto; align-items: center; gap: 10px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--border); border-radius: var(--radius); }
.ready { border-left-color: #69db7c; background: var(--surface-3); }
.claimed { opacity: 0.55; }
.mark { display: grid; place-items: center; color: #69db7c; font-size: 18px; }
.what { display: grid; gap: 3px; }
.what strong { font-weight: 600; line-height: 1.3; }
.reward { color: var(--text-muted); font-size: 13px; }
progress { width: 100%; height: 5px; margin-top: 3px; appearance: none; border: 0; border-radius: 3px; background: var(--line); overflow: hidden; }
progress::-webkit-progress-bar { background: var(--line); }
progress::-webkit-progress-value { background: var(--brand-red); transition: width 0.5s var(--ease); }
progress::-moz-progress-bar { background: var(--brand-red); }
.count { min-width: 74px; color: var(--text-muted); font-variant-numeric: tabular-nums; text-align: right; }
footer { display: grid; gap: 2px; padding: 11px 12px; border: 1px dashed var(--border); border-radius: var(--radius); }
.paid { border-color: #69db7c; border-style: solid; }
.muted { margin: 10px 0 0; font-size: 13px; }
@media (max-width: 560px) { .tabs strong { font-size: 15px; line-height: 1.15; hyphens: auto; } .count { min-width: 0; } li { gap: 8px; padding: 9px 10px; } }
</style>
