<script setup lang="ts">
import { toRaw } from 'vue'
import { formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import { bonusText, METRIC_NAME, questText } from '@/lib/quests'
import { giftText } from '@/lib/rewards'
import type { Gift, HolidayKey, Quest, QuestMetric } from '@/lib/types'
import type { QuestTrack } from '../../types'
import GiftFields from '../boosters/GiftFields.vue'

/** Anzahl, Bonus und Auswahl der Missionen eines Zeitraums oder Feiertags. */
const track = defineModel<QuestTrack>({ required: true })
defineProps<{ metrics: QuestMetric[]; min: number; max: number; holiday?: HolidayKey }>()
const MAX_BOOSTERS = 10
const byOrg = (metric: QuestMetric) => metric === 'MISSIONS' || metric === 'ARRIVALS'
const reward = (q: Quest) => [q.credits ? `${formatNumber(q.credits)} Credits` : '', ...q.boosters.map(giftText)].filter(Boolean).join(' · ')
/** Beim Entfernen darf keine andere Mission in das offene Formular rutschen. */
const keys = new WeakMap<object, number>()
let next = 0
function keyOf(quest: Quest) {
  const raw = toRaw(quest)
  if (!keys.has(raw)) keys.set(raw, next++)
  return keys.get(raw)
}
const addGift = (boosters: Gift[]) => boosters.push({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })
</script>

<template>
  <div>
    <div class="fields">
      <label class="field">Missionen je Spieler <input v-model.number="track.count" class="input" type="number" min="1" max="20" required /></label>
      <label class="field">Bonus, wenn alle geschafft sind: Credits <input v-model.number="track.bonus.credits" class="input" type="number" min="0" max="100000000" required /></label>
      <label class="full"><input v-model="track.bonus.random" type="checkbox" /> Dazu ein zufälliger Booster</label>
    </div>
    <details>
      <summary><b>Feste Booster im Bonus</b> <span class="muted">{{ bonusText({ credits: 0, random: false, boosters: track.bonus.boosters }) || 'keine' }}</span></summary>
      <div class="quest">
        <fieldset v-for="(_, b) in track.bonus.boosters" :key="b">
          <legend>Booster {{ b + 1 }}</legend>
          <GiftFields v-model="track.bonus.boosters[b]!" />
          <button type="button" class="btn btn-small" @click="track.bonus.boosters.splice(b, 1)">Booster {{ b + 1 }} entfernen</button>
        </fieldset>
        <button type="button" class="btn btn-small" :disabled="track.bonus.boosters.length >= MAX_BOOSTERS" @click="addGift(track.bonus.boosters)">Booster hinzufügen</button>
      </div>
    </details>
    <h3>Auswahl, {{ track.quests.length }} Missionen</h3>
    <details v-for="(quest, i) in track.quests" :key="keyOf(quest)">
      <summary><b>{{ questText(quest, holiday) }}</b> <span class="muted">{{ reward(quest) || 'noch keine Belohnung' }}</span></summary>
      <div class="quest">
        <div class="fields">
          <label class="field">Ziel
            <select v-model="quest.metric" class="input" @change="byOrg(quest.metric) || delete quest.org"><option v-for="key in metrics" :key="key" :value="key">{{ METRIC_NAME[key] }}</option></select>
          </label>
          <label v-if="byOrg(quest.metric)" class="field">Organisation
            <select class="input" :value="quest.org ?? ''" @change="quest.org = ($event.target as HTMLSelectElement).value as Quest['org'] || undefined">
              <option value="">alle</option><option v-for="(name, org) in ORG_NAMES" :key="org" :value="org">{{ name }}</option>
            </select>
          </label>
          <label class="field">Anzahl <input v-model.number="quest.target" class="input" type="number" min="1" max="1000000000" required /></label>
          <label class="field">Credits <input v-model.number="quest.credits" class="input" type="number" min="0" max="100000000" required /></label>
          <label class="field full">Eigener Text, leer für den automatischen <input class="input" maxlength="80" :value="quest.title ?? ''" @input="quest.title = ($event.target as HTMLInputElement).value || undefined" /></label>
        </div>
        <fieldset v-for="(_, b) in quest.boosters" :key="b">
          <legend>Booster {{ b + 1 }}</legend>
          <GiftFields v-model="quest.boosters[b]!" />
          <button type="button" class="btn btn-small" @click="quest.boosters.splice(b, 1)">Booster {{ b + 1 }} entfernen</button>
        </fieldset>
        <div class="actions">
          <button type="button" class="btn btn-small" :disabled="quest.boosters.length >= MAX_BOOSTERS" @click="addGift(quest.boosters)">Booster hinzufügen</button>
          <button type="button" class="btn btn-small" :disabled="track.quests.length <= min" @click="track.quests.splice(i, 1)">Mission entfernen</button>
        </div>
      </div>
    </details>
    <div class="actions"><button type="button" class="btn" :disabled="track.quests.length >= max" @click="track.quests.push({ metric: 'MISSIONS', target: 5, credits: 2000, boosters: [] })">Mission hinzufügen</button></div>
  </div>
</template>

<style scoped>
details { border-top: 1px solid var(--line); }
summary { padding: 9px 0; cursor: pointer; }
h3 { margin: 16px 0 8px; font-size: 16px; }
.quest { padding: 4px 0 16px 18px; }
.full .input { width: min(100%, 460px); }
fieldset { margin: 10px 0; padding: 8px 12px 12px; border: 1px solid var(--line); }
</style>
