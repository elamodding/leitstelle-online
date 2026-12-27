<script setup lang="ts">
import { computed, nextTick, onMounted, ref, useTemplateRef, watch } from 'vue'
import ConfirmButton from '@/admin/components/ConfirmButton.vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock, formatNumber, formatRelative, formatSpan } from '@/lib/format'
import { clash, planTime } from '@/lib/plans'
import type { MissionPlan, PlanOverview, Vehicle } from '@/lib/types'
import { usePlans } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import OrgIcon from './OrgIcon.vue'
import ShiftPicker from './ShiftPicker.vue'

/** Dienstplan der Aufträge mit festem Beginn: links die Liste, rechts Einteilung und Ablösung. */
const props = defineProps<{ start?: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const plans = usePlans()
const busy = ref(false)
const openId = ref<number | undefined>(props.start)
const first = ref<number[]>([])
const second = ref<number[]>([])
const relieved = ref(false)

onMounted(() => plans.load())
const list = computed(() => plans.data?.plans ?? [])
const groups = computed(() => [
  { title: 'Zugesagt', plans: list.value.filter((p) => p.accepted), empty: 'Noch nichts zugesagt.' },
  { title: 'Neue Aufträge', plans: list.value.filter((p) => !p.accepted), empty: 'Gerade liegt kein neuer Auftrag vor. Während du spielst, kommen von selbst welche dazu.' },
])
const plan = computed(() => list.value.find((p) => p.id === openId.value))
const reliefs = computed(() => plans.data?.reliefs ?? [])

const own = computed(() => [...game.vehicles.values()].filter((v) => v.userId === game.me?.id))
const present = (ids: number[]) => ids.filter((id) => game.vehicles.has(id))
// Nur beim Wechsel des Auftrags übernehmen, sonst gingen eigene Änderungen bei jeder Meldung verloren.
watch(() => plan.value?.id, () => {
  first.value = present(plan.value?.shifts[0] ?? [])
  second.value = present(plan.value?.shifts[1] ?? [])
  relieved.value = second.value.length > 0
}, { immediate: true })
watch(relieved, (on) => {
  if (!on) second.value = []
})
watch(list, (now) => {
  if (openId.value === undefined || !now.some((p) => p.id === openId.value)) openId.value = (now.find((p) => !p.accepted) ?? now[0])?.id
}, { immediate: true })

const details = useTemplateRef<HTMLElement>('details')
/** Am Handy steht die Einteilung unter der Liste, sonst sähe es aus, als passierte nichts. */
async function show(id: number) {
  openId.value = id
  await nextTick()
  if (matchMedia('(max-width: 820px)').matches) details.value?.scrollIntoView({ block: 'start' })
}

const same = (a: number[], b: number[]) => a.length === b.length && a.every((id) => b.includes(id))
const changed = computed(() => !!plan.value && (!plan.value.accepted || !same(first.value, plan.value.shifts[0] ?? []) || !same(second.value, plan.value.shifts[1] ?? [])))

function note(vehicle: Vehicle) {
  if (!plan.value) return undefined
  const other = clash(vehicle.id, plan.value, list.value)
  if (other) return `zur selben Zeit eingeteilt: ${other.keyword}`
  return vehicle.outOfService ? 'außer Dienst gestellt' : undefined
}

async function run(action: () => Promise<PlanOverview>) {
  busy.value = true
  const ok = await plans.change(action)
  busy.value = false
  return ok
}
async function save(p: MissionPlan) {
  if (await run(() => api.acceptPlan(p.id, first.value, second.value))) game.toast(p.accepted ? 'Einteilung gespeichert' : `„${p.keyword}“ zugesagt`)
}
const summary = (p: MissionPlan) => (p.minutes ? formatSpan(p.minutes * 60) : 'Krankentransport')
const keywordOf = (id: number) => game.missions.get(id)?.keyword ?? 'Einsatz'
</script>

<template>
  <BaseDialog title="Einsatzplanung" wide @close="emit('close')">
    <div class="board">
      <nav aria-label="Aufträge">
        <section v-for="group in groups" :key="group.title">
          <h3>{{ group.title }} <span class="muted">{{ group.plans.length }}</span></h3>
          <ul v-if="group.plans.length">
            <li v-for="p in group.plans" :key="p.id">
              <button type="button" class="job" :aria-pressed="p.id === openId" @click="show(p.id)">
                <time>{{ formatClock(p.startsAt) }}</time>
                <span class="words"><strong>{{ p.keyword }}</strong><small class="muted">{{ p.address }}</small><small>{{ formatRelative(p.startsAt, game.now) }} · {{ summary(p) }} · {{ formatNumber(p.credits) }} Credits</small></span>
                <OrgIcon :org="p.org" :size="18" />
              </button>
            </li>
          </ul>
          <p v-else class="muted">{{ group.empty }}</p>
        </section>
        <section v-if="reliefs.length">
          <h3>Ablösungen <span class="muted">{{ reliefs.length }}</span></h3>
          <ul>
            <li v-for="r in reliefs" :key="r.id">
              <button type="button" class="job" @click="game.dialog = { kind: 'mission', id: r.missionId }">
                <time>{{ formatClock(r.dueAt) }}</time>
                <span class="words"><strong>{{ keywordOf(r.missionId) }}</strong><small>{{ r.coming ? 'Ablösung ist unterwegs' : `${r.arriving.length} für ${r.leaving.length} Fahrzeuge` }}</small></span>
              </button>
            </li>
          </ul>
        </section>
      </nav>

      <article v-if="plan" ref="details">
        <header class="head">
          <h2>{{ plan.keyword }}</h2>
          <p>{{ plan.description }}</p>
          <dl>
            <div><dt>Zeit</dt><dd>{{ planTime(plan, game.now) }}</dd></div>
            <div><dt>Ort</dt><dd><button type="button" class="link" @click="(game.focusOn(plan.lat, plan.lon), emit('close'))">{{ plan.address }}</button></dd></div>
            <div><dt>Vergütung</dt><dd>{{ formatNumber(plan.credits) }} Credits</dd></div>
          </dl>
          <p v-if="game.limits.planBonus || (plan.reliefAt && game.limits.reliefBonus)" class="bonus">
            <span v-if="game.limits.planBonus">+{{ game.limits.planBonus }} %, wenn alles Nötige eingeteilt ist und spätestens eine halbe Stunde nach dem Beginn losfährt.</span>
            <span v-if="plan.reliefAt && game.limits.reliefBonus"> +{{ game.limits.reliefBonus }} %, wenn die Ablösung ohne Lücke klappt.</span>
          </p>
        </header>
        <div class="shifts">
          <ShiftPicker v-model="first" :title="relieved ? `1. Schicht, ab ${formatClock(plan.startsAt)} Uhr` : 'Fahrzeuge'" :needs="plan.needs" :pool="own" :place="plan" :note="note" :taken="second" />
          <ShiftPicker v-if="relieved && plan.reliefAt" v-model="second" :title="`Ablösung, fährt um ${formatClock(plan.reliefAt)} Uhr los`" :needs="plan.needs" :pool="own" :place="plan" :note="note" :taken="first" />
        </div>
        <label v-if="plan.reliefAt" class="relief"><input v-model="relieved" type="checkbox" /> Zur Hälfte ablösen lassen. Die erste Schicht rückt erst ein, wenn die zweite da ist.</label>
        <p class="muted">Zum Beginn fahren die Fahrzeuge von selbst los, auch wenn du nicht im Spiel bist. Bis dahin kannst du sie ganz normal einsetzen. Wer dann noch arbeitet, kommt direkt danach.</p>
      </article>
      <p v-else class="muted none">Wähle links einen Auftrag aus.</p>
    </div>

    <template v-if="plan" #footer>
      <button class="btn btn-primary" :disabled="busy || !first.length || !changed" @click="save(plan)">{{ plan.accepted ? 'Einteilung speichern' : 'Zusagen' }}</button>
      <ConfirmButton v-if="plan.accepted" title="Auftrag absagen" text="Der Auftrag verschwindet aus deinem Plan. Das kostet nichts." :disabled="busy" @confirm="run(() => api.dropPlan(plan!.id))">Absagen</ConfirmButton>
      <button v-else class="btn" :disabled="busy" @click="run(() => api.dropPlan(plan!.id))">Ablehnen</button>
      <span v-if="!first.length" class="muted">Teile zuerst mindestens ein Fahrzeug ein.</span>
    </template>
  </BaseDialog>
</template>

<style scoped>
.board { display: grid; grid-template-columns: minmax(270px, 1fr) minmax(0, 3fr); height: 100%; }
nav { display: grid; gap: 18px; align-content: start; padding: 14px; overflow-y: auto; background: var(--brand-black); }
nav section { display: grid; gap: 6px; }
article { display: grid; gap: 14px; align-content: start; min-width: 0; padding: 16px 20px 24px; overflow-y: auto; }
h2, h3, p { margin: 0; }
h2 { font-size: 26px; line-height: 1.15; }
h3 { font-size: 18px; }
ul { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
.job { display: grid; grid-template-columns: 58px minmax(0, 1fr) auto; align-items: start; gap: 8px; width: 100%; padding: 9px 10px; border: 0; border-left: 3px solid transparent; background: var(--surface-1); color: inherit; text-align: left; cursor: pointer; }
.job:hover { background: var(--surface-2); }
.job[aria-pressed='true'] { border-left-color: var(--brand-red); background: var(--surface-3); }
time { font: 600 21px/1.1 var(--font-head); font-variant-numeric: tabular-nums; }
.words { display: grid; gap: 1px; min-width: 0; overflow-wrap: anywhere; }
.head { display: grid; gap: 8px; }
dl { display: flex; flex-wrap: wrap; gap: 8px 28px; margin: 0; }
dt { color: var(--text-muted); font-size: 13px; }
dd { margin: 0; font-weight: 600; }
.bonus { color: #6fd487; }
.shifts { display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 22px; }
.none { padding: 20px; }
@media (max-width: 820px) {
  .board { grid-template-columns: minmax(0, 1fr); height: auto; }
  nav, article { overflow: visible; padding: 12px; }
}
</style>
