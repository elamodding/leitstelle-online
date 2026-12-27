<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock } from '@/lib/format'
import type { Mission, Vehicle } from '@/lib/types'
import { usePlans } from '@/lists'
import ShiftPicker from './ShiftPicker.vue'

/** Ablösung im laufenden Einsatz: wer geht, wer dafür kommt und wann. */
const props = defineProps<{ mission: Mission }>()
const game = useGame()
const plans = usePlans()
const open = ref(false)
const busy = ref(false)
const leaving = ref<number[]>([])
const arriving = ref<number[]>([])
const minutes = ref(0)
const TIMES = [[0, 'sofort'], [15, 'in 15 Minuten'], [30, 'in 30 Minuten'], [60, 'in 1 Stunde'], [90, 'in 1½ Stunden'], [120, 'in 2 Stunden']] as const

onMounted(() => plans.load())
const mine = computed(() => [...game.vehicles.values()].filter((v) => v.userId === game.me?.id))
const reliefs = computed(() => (plans.data?.reliefs ?? []).filter((r) => r.missionId === props.mission.id))
const busyIds = computed(() => new Set(reliefs.value.flatMap((r) => [...r.leaving, ...r.arriving])))
const here = computed(() => mine.value.filter((v) => v.missionId === props.mission.id && !busyIds.value.has(v.id)))
const others = computed(() => mine.value.filter((v) => v.missionId !== props.mission.id && !busyIds.value.has(v.id)))
const names = (ids: number[]) => ids.map((id) => game.vehicles.get(id)?.callsign).filter(Boolean).join(', ')
/** Der ganze Bedarf der Lage, ohne das, was schon da ist: Die Ablösung soll ihn übernehmen. */
const needs = computed(() => props.mission.requirements.map((r) => ({ ...r, present: 0 })))
const note = (v: Vehicle) => (v.missionId ? 'gerade in einem anderen Einsatz' : v.offDuty ? 'gerade nicht im Dienst' : undefined)

function begin() {
  leaving.value = here.value.map((v) => v.id)
  arriving.value = []
  minutes.value = 0
  open.value = true
}
async function save() {
  busy.value = true
  const left = here.value.filter((v) => leaving.value.includes(v.id)).map((v) => v.id)
  if (await plans.change(() => api.planRelief(props.mission.id, left, arriving.value, minutes.value))) open.value = false
  busy.value = false
}
async function cancel(id: number) {
  busy.value = true
  await plans.change(() => api.cancelRelief(id))
  busy.value = false
}
function toggle(id: number) {
  leaving.value = leaving.value.includes(id) ? leaving.value.filter((x) => x !== id) : [...leaving.value, id]
}
</script>

<template>
  <section v-if="!game.me?.session && (reliefs.length || (game.has('missionPlans') && here.length))" class="relief">
    <h3>Ablösung</h3>
    <div v-for="r in reliefs" :key="r.id" class="planned">
      <p><b>{{ r.coming ? 'Unterwegs' : `Um ${formatClock(r.dueAt)} Uhr` }}:</b> {{ names(r.arriving) || 'Ablösung' }} <span class="muted">für {{ names(r.leaving) || 'die bisherigen Fahrzeuge' }}</span></p>
      <button class="btn btn-small" :disabled="busy" @click="cancel(r.id)">Streichen</button>
    </div>
    <template v-if="open">
      <fieldset>
        <legend>Wer wird abgelöst?</legend>
        <label v-for="v in here" :key="v.id"><input type="checkbox" :checked="leaving.includes(v.id)" @change="toggle(v.id)" /> <b>{{ game.typeOf(v)?.shortName }}</b> {{ v.callsign }}</label>
      </fieldset>
      <ShiftPicker v-model="arriving" title="Wer kommt dafür?" :needs="needs" :pool="others" :place="mission" :note="note" />
      <label class="when">Losfahren <select v-model="minutes" class="input"><option v-for="[value, label] in TIMES" :key="value" :value="value">{{ label }}</option></select></label>
      <p class="muted">Die bisherigen Fahrzeuge rücken erst ein, wenn die neuen da sind.</p>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !leaving.length || !arriving.length" @click="save">Ablösung planen</button>
        <button class="btn" @click="open = false">Abbrechen</button>
      </div>
    </template>
    <template v-else-if="here.length">
      <p v-if="!reliefs.length" class="muted">Der Einsatz dauert länger. Du kannst deine Fahrzeuge ohne Lücke austauschen.</p>
      <button class="btn btn-small" @click="begin">Ablösung planen</button>
    </template>
  </section>
</template>

<style scoped>
.relief { display: grid; gap: 10px; justify-items: start; min-width: 0; }
.relief > * { max-width: 100%; }
.relief > .shift, fieldset, .planned { width: 100%; }
h3, p { margin: 0; }
h3 { font-size: 20px; }
fieldset { display: grid; gap: 4px; margin: 0; padding: 0; border: 0; }
legend { padding: 0 0 4px; font-weight: 600; }
.planned { display: flex; align-items: center; gap: 10px; padding: 8px 10px; background: var(--surface-2); }
.planned p { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.when { display: flex; align-items: center; gap: 8px; }
.when .input { width: auto; }
.actions { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
