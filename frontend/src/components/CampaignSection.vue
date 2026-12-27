<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber, formatSpan } from '@/lib/format'
import { factorOf } from '@/lib/rewards'
import type { Building, CampaignOutcome } from '@/lib/types'

/** Neues Personal: bezahlte Werbung oder, bei ehrenamtlichen Wachen, selbst erdachte oder gegen Credits geplante Öffentlichkeitsarbeit. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const STRENGTHS = ['Aushang', 'Anzeigen', 'Regionale Kampagne', 'Große Kampagne', 'Kampagne im ganzen Land']
const PLANS = ['Aushänge und Flyer', 'Infostand', 'Besuche und Vorführung', 'Tag der offenen Tür', 'Aktionswoche']
const MIN_LENGTH = 20
/** Lässt planen, statt selbst zu schreiben. */
const planned = ref(false)
const strength = ref(2)
const days = ref(3)
const text = ref('')
const busy = ref(false)
const outcome = ref<CampaignOutcome>()
const answers = ref<string[]>([])

const campaign = computed(() => props.building.campaign)
const full = computed(() => props.building.personnel >= props.building.personnelCapacity)
const cost = computed(() => strength.value * days.value * (props.building.volunteer ? game.limits.campaignPlanCost : game.limits.campaignCost))
const expected = computed(() => Math.max(1, Math.round(strength.value * days.value * game.limits.campaignMembers * boost.value)))
/** Mit Booster ist die Aktion schneller fertig und bringt mehr Leute. */
const boost = computed(() => factorOf(game.world.rewards, 'STAFF', game.now))
const step = computed(() => Math.round(game.limits.campaignHours * 60 / boost.value) * 60)
const remaining = computed(() => (new Date(campaign.value?.endsAt ?? 0).getTime() - game.now) / 1000)
const raterName = (by?: string) => (by === 'AI' ? 'KI-Bewertung' : 'Bewertung nach festen Regeln')

async function advertise() {
  busy.value = true
  const building = await game.attempt(() => (props.building.volunteer ? api.planCampaign : api.advertise)(props.building.id, strength.value, days.value))
  if (building) {
    outcome.value = undefined
    game.apply({ type: 'building.updated', at: '', data: building })
  }
  busy.value = false
}
function submit() {
  outcome.value = undefined
  return rate(() => api.publicRelations(props.building.id, text.value, days.value))
}
const answer = () => rate(() => api.answerRelations(props.building.id, answers.value))
async function rate(call: () => Promise<CampaignOutcome>) {
  busy.value = true
  const result = await game.attempt(call)
  busy.value = false
  if (!result) return
  answers.value = result.questions.map(() => '')
  outcome.value = result
  if (result.started) text.value = ''
  game.apply({ type: 'building.updated', at: '', data: result.building })
}
</script>

<template>
  <div class="campaign" data-guide="campaign">
    <template v-if="campaign">
      <p>
        <strong>{{ campaign.kind === 'PAID' ? 'Personalwerbung' : 'Öffentlichkeitsarbeit' }} läuft</strong>, Stärke {{ campaign.strength }} von 5,
        neu dabei: {{ campaign.joined }}, noch {{ formatDuration(remaining) }}
      </p>
      <p v-if="campaign.reason" class="muted"><template v-if="campaign.ratedBy">{{ raterName(campaign.ratedBy) }}: </template>{{ campaign.reason }}</p>
    </template>
    <p v-else-if="full" class="muted">Alle Plätze sind besetzt. Mit einer Erweiterung ist wieder Raum für neue Leute.</p>
    <template v-else>
    <div v-if="building.volunteer" class="choice" role="group" aria-label="Wer plant die Aktion?">
      <button type="button" class="btn" :class="{ on: !planned }" :aria-pressed="!planned" @click="planned = false">Selbst planen</button>
      <button type="button" class="btn" :class="{ on: planned }" :aria-pressed="planned" @click="planned = true">Planen lassen</button>
    </div>
    <form v-if="building.volunteer && !planned && outcome?.questions.length" @submit.prevent="answer">
      <p role="status"><strong>{{ outcome.ratedBy === 'AI' ? 'Die KI hat Rückfragen' : 'Es gibt noch Rückfragen' }}</strong></p>
      <blockquote>{{ text }}</blockquote>
      <label v-for="(question, i) in outcome.questions" :key="question" class="question">{{ question }}
        <textarea v-model="answers[i]" class="input" rows="2" maxlength="400" />
      </label>
      <div class="bar">
        <button type="button" class="btn" :disabled="busy" @click="outcome = undefined">Text ändern</button>
        <button class="btn btn-primary" :disabled="busy">{{ busy ? 'Wird bewertet …' : answers.some((a) => a.trim()) ? 'Antworten und starten' : 'Ohne Antwort starten' }}</button>
      </div>
      <p class="muted">Gute Antworten machen die Aktion stärker. Danach folgt die Bewertung.</p>
    </form>
    <form v-else-if="building.volunteer && !planned" @submit.prevent="submit">
      <label :for="`pr-${building.id}`">Wie gewinnst du neue Mitglieder?</label>
      <textarea :id="`pr-${building.id}`" v-model="text" class="input" rows="4" :minlength="MIN_LENGTH" maxlength="800" required placeholder="Beschreibe deine Aktion: Was macht ihr, wo, wann und für wen? Zum Beispiel ein Tag der offenen Tür, Besuche in Schulen oder ein Infostand." />
      <p v-if="outcome && !outcome.started" class="rejected" role="status">Daraus wird leider nichts. {{ raterName(outcome.ratedBy) }}: {{ outcome.reason }}</p>
      <div class="bar">
        <label>Dauer <select v-model="days" class="input"><option v-for="n in 3" :key="n" :value="n">{{ formatSpan(n * step) }}</option></select></label>
        <button class="btn btn-primary" :disabled="busy || text.trim().length < MIN_LENGTH">{{ busy ? 'Wird bewertet …' : 'Aktion starten' }}</button>
      </div>
      <p class="muted">
        Kostet nichts. Je sinnvoller die Idee, desto mehr Leute kommen.{{ boost > 1 ? ' Durch Booster oder Verbandsprojekt geht es schneller und es kommen mehr.' : '' }}
        <template v-if="game.has('aiRating')">Eine KI bewertet sie, dafür geht nur dieser Text an einen KI-Dienst. Schreib keine persönlichen Daten hinein.</template>
        <template v-else>Bewertet wird nach festen Regeln auf diesem Server.</template>
      </p>
    </form>
    <form v-else @submit.prevent="advertise">
      <div class="bar">
        <label>{{ building.volunteer ? 'Aktion' : 'Werbung' }} <select v-model="strength" class="input"><option v-for="(name, i) in building.volunteer ? PLANS : STRENGTHS" :key="name" :value="i + 1">{{ i + 1 }}: {{ name }}</option></select></label>
        <label>Dauer <select v-model="days" class="input"><option v-for="n in 3" :key="n" :value="n">{{ formatSpan(n * step) }}</option></select></label>
        <button class="btn btn-primary" :disabled="busy || game.funds < cost">Für {{ formatNumber(cost) }} Credits {{ building.volunteer ? 'planen lassen' : 'werben' }}</button>
      </div>
      <p class="muted"><template v-if="building.volunteer">Jemand plant die Aktion für dich, du musst nichts schreiben. </template>Bringt etwa {{ expected }} {{ expected === 1 ? 'Person' : 'Personen' }}, verteilt über die Laufzeit.<template v-if="boost > 1"> Booster und Verbandsprojekt sind schon eingerechnet.</template></p>
    </form>
    </template>
  </div>
</template>

<style scoped>
.campaign, form { display: grid; gap: 8px; }
.campaign { margin: 0 10px 10px; padding: 10px; border: 1px solid var(--line); border-radius: var(--radius); }
.bar { display: flex; flex-wrap: wrap; align-items: end; gap: 10px; }
.bar label { display: flex; align-items: center; gap: 6px; }
.bar .btn { margin-left: auto; }
.choice { display: flex; gap: 6px; }
.choice .on { border-color: var(--brand-red); font-weight: 600; }
.rejected { color: var(--fms-3); }
textarea { font: inherit; }
.question { display: grid; gap: 4px; }
blockquote { margin: 0; padding-left: 10px; border-left: 3px solid var(--line); white-space: pre-line; overflow-wrap: anywhere; }
</style>
