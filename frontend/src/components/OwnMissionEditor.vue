<script setup lang="ts">
import { computed, onBeforeUnmount, provide, ref, watch } from 'vue'
import { useGame } from '@/game'
import MissionForm from '@/admin/components/MissionForm.vue'
import { describeMission, describeOrigin } from '@/admin/missionText'
import type { MissionContent, MissionSection } from '@/admin/types'
import { MISSION_CHOICES, type MissionChoices } from '@/lib/missionChoices'
import { cleanDraft, firstStation } from '@/lib/ownMissions'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { OwnMission, OwnMissionChoices, OwnMissionPay } from '@/lib/types'

/** Baukasten für einen eigenen Einsatz, Schritt für Schritt. Speichern geht jederzeit, auch halb fertig. */
const props = defineProps<{ mission?: OwnMission; choices: OwnMissionChoices; trialsLeft: number; busy: boolean; dirty: boolean }>()
const emit = defineEmits<{ save: []; back: []; trial: [buildingId: number, call: boolean] }>()
const data = defineModel<MissionContent>({ required: true })
const game = useGame()

const shared = computed<MissionChoices>(() => ({
  ...props.choices, roles: props.choices.roles.map((r) => ({ key: r.key, label: r.name })), player: true,
}))
provide(MISSION_CHOICES, shared)

type Step = MissionSection | 'DONE'
const STEPS: { key: Step; label: string; hint: string }[] = [
  { key: 'SITUATION', label: 'Lage', hint: 'Was ist los? Schreib die Lage so, wie sie im Einsatzfenster stehen soll, in eigenen Worten und ohne echte Namen.' },
  { key: 'NEEDS', label: 'Bedarf', hint: 'Welche Fahrzeuge, Leute und Mengen braucht es? Danach richtet sich auch, wer den Einsatz bekommen kann.' },
  { key: 'PERSONS', label: 'Personen', hint: 'Gibt es Verletzte oder Festgenommene? Beides ist freiwillig.' },
  { key: 'COURSE', label: 'Verlauf', hint: 'Alles hier ist freiwillig: ein besonderer Ablauf, Nachforderungen und was passiert, wenn niemand kommt.' },
  { key: 'CALL', label: 'Notruf', hint: 'Mit diesen Texten kann der Einsatz als Anruf hereinkommen. Ohne sie erscheint er einfach in der Liste.' },
  { key: 'ORIGIN', label: 'Wo und wann', hint: 'Bei welchen Wachen, an welchen Orten und bei welchem Wetter entsteht der Einsatz?' },
  { key: 'DONE', label: 'Prüfen', hint: 'So sieht dein Einsatz aus. Probier ihn aus, bevor du ihn einreichst.' },
]
/** Hier entscheidet sich, was der Einsatz bringt. */
const PAID_STEPS: Step[] = ['NEEDS', 'PERSONS', 'COURSE', 'DONE']
const step = ref<Step>('SITUATION')
const index = computed(() => STEPS.findIndex((s) => s.key === step.value))
const lines = computed(() => {
  const shown = cleanDraft(data.value)
  return [...describeMission(shown, shared.value).filter((l) => l.label !== 'Credits'), ...describeOrigin(shown, shared.value)]
})

const stations = computed(() => [...game.buildings.values()].filter((b) => b.slots && b.userId === game.me?.id).sort((a, b) => a.name.localeCompare(b.name, 'de')))
const station = ref(firstStation(stations.value, data.value.org, (b) => game.buildingType.get(b.typeId)?.org))
const asCall = ref(false)

/** Die Vergütung legt das Spiel fest. Gefragt wird erst nach einer kurzen Pause, und nur, wenn sich daran etwas geändert haben kann. */
const PAY_DELAY_MS = 500
const pay = ref<OwnMissionPay>()
const failed = ref(false)
const asked = computed(() => {
  const { org, requirements, durationSeconds, patients, prisoners, reinforcements } = cleanDraft(data.value)
  return JSON.stringify({ org, requirements, durationSeconds, patients, prisoners, reinforcements })
})
let timer: ReturnType<typeof setTimeout> | undefined
let round = 0
watch(asked, (now, before) => {
  clearTimeout(timer)
  const mine = ++round
  timer = setTimeout(async () => {
    const result = await api.ownMissionPay(JSON.parse(now) as MissionContent).catch(() => undefined)
    if (mine !== round) return
    pay.value = result
    failed.value = !result
  }, before === undefined ? 0 : PAY_DELAY_MS)
}, { immediate: true })
onBeforeUnmount(() => { clearTimeout(timer); round++ })
</script>

<template>
  <form class="editor" novalidate @submit.prevent="emit('save')">
    <nav aria-label="Schritte">
      <button v-for="(s, i) in STEPS" :key="s.key" type="button" :aria-current="step === s.key ? 'step' : undefined" @click="step = s.key"><b>{{ i + 1 }}</b>{{ s.label }}</button>
    </nav>
    <div class="body">
      <p class="muted">{{ STEPS[index]?.hint }}</p>
      <MissionForm v-show="step !== 'DONE'" v-model="data" community :section="step === 'DONE' ? 'SITUATION' : step" />
      <details v-if="pay && PAID_STEPS.includes(step)" class="pay">
        <summary>Vergütung: <strong>{{ formatNumber(pay.credits) }} Credits</strong><small class="muted">berechnet das Spiel aus deinen Angaben</small></summary>
        <dl>
          <template v-for="part in pay.parts" :key="part.label"><dt>{{ part.label }}</dt><dd>{{ formatNumber(part.credits) }}</dd></template>
          <template v-for="(credits, i) in pay.reinforcements" :key="i"><dt>Nachforderung {{ i + 1 }}</dt><dd>{{ formatNumber(credits) }} zusätzlich</dd></template>
        </dl>
        <p class="muted">Mehr Fahrzeuge, Leute, Mengen, Ausbildungen, Verletzte und längere Arbeit bringen mehr. Personen zählen im Durchschnitt: Kommen sie nur selten vor, bringen sie weniger. Die Summe ist auf 50 Credits gerundet. Selbst eintragen kannst du sie nicht, nur das Team kann sie bei der Prüfung ändern.</p>
        <p v-if="mission?.credits !== undefined && mission.credits !== pay.credits" class="muted">In der Galerie gilt gerade die Vergütung der freigegebenen Fassung: {{ formatNumber(mission.credits) }} Credits.</p>
      </details>
      <p v-else-if="failed && PAID_STEPS.includes(step)" class="muted">Die Vergütung lässt sich gerade nicht ausrechnen. Ändere etwas oder warte einen Moment, dann versucht es das Spiel noch einmal. Speichern geht trotzdem.</p>
      <template v-if="step === 'DONE'">
        <dl><template v-for="(line, i) in lines" :key="i"><dt>{{ line.label }}</dt><dd>{{ line.text }}</dd></template></dl>
        <p v-if="dirty" class="note">Speichere zuerst, dann prüft das Spiel deinen Einsatz.</p>
        <p v-else-if="mission?.problem" class="note">{{ mission.problem }}</p>
        <template v-else-if="mission">
          <p class="fine">Alles da.</p>
          <fieldset>
            <legend>Probelauf</legend>
            <p class="muted">Der Einsatz entsteht einmal bei der Wache, die du wählst. Er bringt keine Credits. Heute sind noch {{ trialsLeft }} möglich.</p>
            <div class="row">
              <select v-model="station" class="input" aria-label="Wache"><option v-for="s in stations" :key="s.id" :value="s.id">{{ s.name }}</option></select>
              <label v-if="data.call && game.has('emergencyCalls')" class="check"><input v-model="asCall" type="checkbox" /> als Notruf</label>
              <button type="button" class="btn" :disabled="busy || !trialsLeft || station === undefined" @click="emit('trial', station!, asCall)">Ausprobieren</button>
            </div>
          </fieldset>
          <p class="muted">Einreichen kannst du ihn in der Übersicht unter „Meine Einsätze“.</p>
        </template>
      </template>
    </div>
    <footer>
      <button type="button" class="btn btn-quiet" @click="emit('back')">Zur Übersicht</button>
      <i />
      <button v-if="index" type="button" class="btn" @click="step = STEPS[index - 1]!.key">Zurück</button>
      <button v-if="index < STEPS.length - 1" type="button" class="btn" @click="step = STEPS[index + 1]!.key">Weiter</button>
      <button class="btn btn-primary" :disabled="busy || !dirty">Speichern</button>
    </footer>
  </form>
</template>

<style scoped>
.editor { display: grid; }
nav { position: sticky; top: 0; z-index: 2; display: flex; overflow-x: auto; padding: 0 8px; background: var(--surface-1); border-bottom: 1px solid var(--line); }
nav button { display: flex; align-items: center; gap: 6px; flex: none; padding: 11px 10px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); }
nav b { display: grid; place-items: center; width: 20px; height: 20px; border-radius: 50%; background: var(--surface-3); font-size: 12px; }
nav [aria-current] { border-color: var(--brand-red); color: #fff; font-weight: 600; }
nav [aria-current] b { background: var(--brand-red); }
.body { display: grid; grid-template-columns: minmax(0, 1fr); gap: 14px; padding: 14px; }
.body p { margin: 0; }
dl { display: grid; grid-template-columns: minmax(90px, 160px) minmax(0, 1fr); gap: 6px 14px; margin: 0; padding: 12px; background: var(--surface-2); border-radius: var(--radius); }
dt { color: var(--text-muted); }
dd { margin: 0; overflow-wrap: anywhere; }
.note { padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--fms-3); }
.fine { padding: 10px 12px; background: var(--surface-2); border-left: 3px solid #69db7c; }
.pay { padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--brand-red); }
.pay summary { cursor: pointer; }
.pay small { margin-left: 10px; }
.pay dl { padding: 10px 0; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-top: 8px; }
.row select { flex: 0 1 260px; }
footer { position: sticky; bottom: 0; display: flex; flex-wrap: wrap; gap: 8px; padding: 10px 14px; background: var(--surface-1); border-top: 1px solid var(--line); }
footer i { flex: 1; }
fieldset { min-width: 0; margin: 0; padding: 8px 12px 12px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 5px; font-weight: 600; }
/* Die Formulare stammen aus dem Admin-Bereich, dessen Grundregeln hier fehlen. */
.body :deep(.fields) { display: grid; gap: 10px 14px; grid-template-columns: repeat(auto-fit, minmax(min(190px, 100%), 1fr)); }
.body :deep(.fields .full) { grid-column: 1 / -1; }
.body :deep(.field) { display: grid; gap: 4px; align-content: start; color: var(--text-muted); }
.body :deep(.field .input) { color: var(--text); }
.body :deep(textarea) { min-height: 84px; font: inherit; resize: vertical; }
.body :deep(.actions) { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.body :deep(.check) { display: inline-flex; align-items: center; gap: 6px; }
.body :deep(fieldset p) { margin: 4px 0 8px; }
@media (max-width: 560px) { dl { grid-template-columns: minmax(0, 1fr); gap: 2px; } dd { margin-bottom: 8px; } }
</style>
