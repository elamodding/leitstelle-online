<script setup lang="ts">
import { computed, onMounted, ref, toRaw } from 'vue'
import { formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import { bonusText, METRIC_NAME, questText } from '@/lib/quests'
import { giftText } from '@/lib/rewards'
import type { Gift, Quest, QuestMetric } from '@/lib/types'
import { adminApi } from '../api'
import ConfirmButton from '../components/ConfirmButton.vue'
import { useAdmin } from '../store'
import type { QuestAdminOverview, QuestPlan } from '../types'
import { useUnsaved } from '../unsaved'
import GiftFields from './boosters/GiftFields.vue'

const admin = useAdmin()
const MAX_BOOSTERS = 10
const MAX_QUESTS = 200
const TRACKS = [
  { key: 'daily', period: 'DAY', title: 'Täglich' },
  { key: 'weekly', period: 'WEEK', title: 'Wöchentlich' },
  { key: 'monthly', period: 'MONTH', title: 'Monatlich' },
] as const
const data = ref<QuestAdminOverview>()
const plan = ref<QuestPlan>()
const busy = ref(false)
const unsaved = computed(() => !!plan.value && JSON.stringify(plan.value) !== JSON.stringify(data.value?.plan))
useUnsaved(() => unsaved.value)

function show(result: QuestAdminOverview | undefined) {
  if (!result) return
  data.value = result
  plan.value = JSON.parse(JSON.stringify(result.plan))
}
onMounted(async () => show(await admin.attempt(adminApi.quests)))

async function send(text: string, action: () => Promise<QuestAdminOverview>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  show(result)
  admin.notify(text)
}
const metrics = Object.entries(METRIC_NAME) as [QuestMetric, string][]
const byOrg = (metric: QuestMetric) => metric === 'MISSIONS' || metric === 'ARRIVALS'
const reward = (q: Quest) => [q.credits ? `${formatNumber(q.credits)} Credits` : '', ...q.boosters.map(giftText)].filter(Boolean).join(' · ')
const stat = (period: string) => data.value?.stats.find((s) => s.period === period)
/** Beim Entfernen darf keine andere Mission in das offene Formular rutschen. */
const keys = new WeakMap<object, number>()
let next = 0
function keyOf(quest: Quest) {
  const raw = toRaw(quest)
  if (!keys.has(raw)) keys.set(raw, next++)
  return keys.get(raw)
}
const addGift = (boosters: Gift[]) => boosters.push({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })
const empty = computed(() => !!plan.value && TRACKS.some((t) => plan.value![t.key].quests.some((q) => !q.credits && !q.boosters.length)))
</script>

<template>
  <section class="page">
    <div class="page-head"><h1>Missionen</h1></div>
    <p v-if="data && !data.enabled" role="alert">Missionen sind zurzeit abgeschaltet. Einschalten kannst du sie unter „System“ bei den Funktionen.</p>
    <p class="muted">Aus diesen Listen bekommt jeder Spieler seine eigene Auswahl: neue um Mitternacht, montags und am Monatsersten. Was jemand nicht schaffen kann, wird nicht ausgewählt, zum Beispiel Rettungsdienst ohne eigenes Rettungsfahrzeug. Änderungen gelten ab dem nächsten Zeitraum, laufende Missionen bleiben, wie sie sind.</p>
    <form v-if="plan" @submit.prevent="send('Missionen gespeichert', () => adminApi.saveQuests(plan!))">
      <section v-for="t in TRACKS" :key="t.key" class="box">
        <h2>{{ t.title }}</h2>
        <p v-if="stat(t.period)" class="muted">Zurzeit: {{ formatNumber(stat(t.period)!.players) }} Spieler, {{ formatNumber(stat(t.period)!.done) }} von {{ formatNumber(stat(t.period)!.quests) }} Missionen geschafft, {{ formatNumber(stat(t.period)!.claimed) }} abgeholt</p>
        <div class="fields">
          <label class="field">Missionen je Spieler <input v-model.number="plan[t.key].count" class="input" type="number" min="1" max="20" required /></label>
          <label class="field">Bonus, wenn alle geschafft sind: Credits <input v-model.number="plan[t.key].bonus.credits" class="input" type="number" min="0" max="100000000" required /></label>
          <label class="full"><input v-model="plan[t.key].bonus.random" type="checkbox" /> Dazu ein zufälliger Booster</label>
        </div>
        <details>
          <summary><b>Feste Booster im Bonus</b> <span class="muted">{{ bonusText({ credits: 0, random: false, boosters: plan[t.key].bonus.boosters }) || 'keine' }}</span></summary>
          <div class="quest">
            <fieldset v-for="(_, b) in plan[t.key].bonus.boosters" :key="b">
              <legend>Booster {{ b + 1 }}</legend>
              <GiftFields v-model="plan[t.key].bonus.boosters[b]!" />
              <button type="button" class="btn btn-small" @click="plan[t.key].bonus.boosters.splice(b, 1)">Booster {{ b + 1 }} entfernen</button>
            </fieldset>
            <button type="button" class="btn btn-small" :disabled="plan[t.key].bonus.boosters.length >= MAX_BOOSTERS" @click="addGift(plan[t.key].bonus.boosters)">Booster hinzufügen</button>
          </div>
        </details>
        <h3>Auswahl, {{ plan[t.key].quests.length }} Missionen</h3>
        <details v-for="(quest, i) in plan[t.key].quests" :key="keyOf(quest)">
          <summary><b>{{ questText(quest) }}</b> <span class="muted">{{ reward(quest) || 'noch keine Belohnung' }}</span></summary>
          <div class="quest">
            <div class="fields">
              <label class="field">Ziel
                <select v-model="quest.metric" class="input" @change="byOrg(quest.metric) || delete quest.org"><option v-for="[key, name] in metrics" :key="key" :value="key">{{ name }}</option></select>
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
              <button type="button" class="btn btn-small" :disabled="plan[t.key].quests.length < 2" @click="plan[t.key].quests.splice(i, 1)">Mission entfernen</button>
            </div>
          </div>
        </details>
        <div class="actions"><button type="button" class="btn" :disabled="plan[t.key].quests.length >= MAX_QUESTS" @click="plan[t.key].quests.push({ metric: 'MISSIONS', target: 5, credits: 2000, boosters: [] })">Mission hinzufügen</button></div>
      </section>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !unsaved || empty">Speichern</button>
        <button type="button" class="btn" :disabled="!unsaved" @click="show(data)">Änderungen verwerfen</button>
        <ConfirmButton title="Zurücksetzen" text="Alle Missionen, Anzahlen und Belohnungen des Spiels wiederherstellen?" :disabled="busy" @confirm="send('Missionen zurückgesetzt', adminApi.resetQuests)">Auf Vorgabe zurücksetzen</ConfirmButton>
        <span v-if="empty" class="muted">Eine Mission hat noch keine Belohnung.</span>
      </div>
    </form>
  </section>
</template>

<style scoped>
form { display: grid; gap: 14px; }
details { border-top: 1px solid var(--line); }
summary { padding: 9px 0; cursor: pointer; }
h3 { margin: 16px 0 8px; font-size: 16px; }
.quest { padding: 4px 0 16px 18px; }
.full .input { width: min(100%, 460px); }
fieldset { margin: 10px 0; padding: 8px 12px 12px; border: 1px solid var(--line); }
</style>
