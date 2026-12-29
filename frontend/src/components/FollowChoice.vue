<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import { useFollow } from '@/follow'
import type { FollowOffer } from '@/lib/courses'
import { formatNumber } from '@/lib/format'
import type { Member, Training } from '@/lib/types'
import FollowOptions from './FollowOptions.vue'

/** Was nach dem Lehrgang passiert: heimfahren oder an der Schule gleich weiterlernen. `pool` sind alle, die mitkommen könnten. */
const props = defineProps<{ training: Training; offers: FollowOffer[]; pool: Member[]; chosen: Member[] }>()
/** Schlüssel des Folgelehrgangs, ohne ihn fahren alle heim. */
const model = defineModel<string>()
const { able, groups } = useFollow()
const name = useId()
const stay = ref(false)
const options = computed(() => groups(props.training, props.offers, props.pool))
const all = computed(() => options.value.flatMap((g) => g.offers))
const offer = computed(() => all.value.find((o) => o.training.key === model.value))
const count = computed(() => (offer.value ? able(props.training, offer.value.training, props.chosen).length : 0))
const rest = computed(() => props.chosen.length - count.value)
function choose(on: boolean) {
  stay.value = on
  model.value = on ? all.value[0]?.training.key : undefined
}
// Ein anderer Lehrgang oder andere Leute: Was es nicht mehr gibt, darf nicht unbemerkt gewählt bleiben.
watch([() => props.training.key, all], ([key], [before]) => {
  if (key !== before || (stay.value && !offer.value)) choose(false)
}, { immediate: true })
defineExpose({ reset: () => choose(false) })
</script>

<template>
  <fieldset class="follow">
    <legend>Nach dem Lehrgang</legend>
    <label class="option" :class="{ on: !stay }">
      <input type="radio" :name="name" :checked="!stay" @change="choose(false)" />
      <span><b>Heimfahrt</b><span class="muted">Das Personal kehrt zur Wache zurück.</span></span>
    </label>
    <label class="option" :class="{ on: stay, off: !all.length }">
      <input type="radio" :name="name" :checked="stay" :disabled="!all.length" @change="choose(true)" />
      <span><b>Folgelehrgang</b><span class="muted">{{ all.length ? 'Das Personal bleibt vor Ort und beginnt direkt mit dem gewünschten Aufbaulehrgang.' : 'Für deine Leute gibt es an dieser Schule danach keinen passenden Lehrgang.' }}</span></span>
    </label>
    <div v-if="stay && offer" class="which">
      <label>Welcher Folgelehrgang?
        <select v-model="model" class="input"><FollowOptions :groups="options" /></select>
      </label>
      <p v-if="chosen.length && !count" class="note">Von den gewählten Leuten kann ihn niemand besuchen. Ihnen fehlt dafür noch etwas, oder sie haben ihn schon.</p>
      <p v-else-if="count > (offer.seats ?? count)" class="note">Dieser Lehrgang hat nur {{ offer.seats }} Plätze. Wähle weniger Leute oder einen anderen Folgelehrgang.</p>
      <p v-else-if="chosen.length"><b>{{ count }} {{ count === 1 ? 'Person bleibt' : 'Personen bleiben' }}</b>, das kostet {{ formatNumber(offer.price * count) }} Credits, sobald der Folgelehrgang beginnt.<template v-if="rest">{{ ' ' }}{{ rest === 1 ? 'Eine Person kann' : `${rest} Personen können` }} ihn nicht besuchen und {{ rest === 1 ? 'fährt' : 'fahren' }} mit dem eigenen Fahrzeug heim, sobald darin niemand mehr lernt.</template></p>
      <p class="muted">Reichen dann deine Credits nicht oder ist kein Platz frei, fahren alle heim und du bekommst Bescheid. Ändern kannst du die Wahl bis zum Ende des Lehrgangs.</p>
    </div>
  </fieldset>
</template>

<style scoped>
.follow { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: 8px; margin: 0 10px 10px; padding: 0; border: 0; min-width: 0; }
legend { padding: 0 0 6px; color: #fff; font-weight: 600; }
.option { display: flex; align-items: flex-start; gap: 10px; padding: 10px 12px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface); cursor: pointer; }
.option.on { border-color: var(--brand-red); }
.option.off { cursor: default; }
.option input { margin-top: 3px; }
.option > span { display: grid; gap: 2px; }
.option b { color: #fff; }
.which { grid-column: 1 / -1; display: grid; gap: 6px; }
.which label { display: grid; gap: 4px; }
.which .input { width: 100%; }
p { margin: 0; }
.note { color: var(--fms-3); }
</style>
