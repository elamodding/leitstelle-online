<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { controlGains } from '@/lib/dispatchers'
import type { Building, ControlKind } from '@/lib/types'
import CenterRules from './CenterRules.vue'
import CenterStations from './CenterStations.vue'
import CenterStatistics from './CenterStatistics.vue'
import DispatcherDesks from './DispatcherDesks.vue'

/** Alles zu einer Leitstelle: Leute, Regeln, Wachen und Statistik. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const busy = ref(false)
const own = computed(() => props.building.userId === game.me?.id && !viewedPlayer)
const control = computed(() => props.building.control!)
const gains = computed(() => controlGains(control.value.gear))
type Tab = 'people' | 'rules' | 'stations' | 'statistics'
const tab = ref<Tab>('people')
const tabs = computed(() => ([
  { key: 'people', label: 'Disponenten' },
  own.value && { key: 'rules', label: 'Regeln' },
  { key: 'stations', label: 'Wachen' },
  own.value && { key: 'statistics', label: 'Statistik' },
] as (false | { key: Tab; label: string })[]).filter((t) => !!t))
const MODES = {
  AWAY: 'Deine Disponenten arbeiten, wenn du nicht im Spiel bist.',
  ANSWER: 'Deine Disponenten arbeiten, wenn du nicht im Spiel bist, und beantworten auch sonst Sprechwünsche.',
  ALWAYS: 'Deine Disponenten arbeiten auch, während du spielst, und übernehmen Einsätze, die liegen bleiben.',
}

async function setKind(kind: ControlKind) {
  busy.value = true
  const result = await game.attempt(() => api.setControlKind(props.building.id, kind))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
</script>

<template>
  <section class="center">
    <div class="intro">
      <p><strong>{{ MODES[control.rules.mode] }}</strong> Sie alarmieren nur, wenn die freien Fahrzeuge der zugeordneten Wachen alles abdecken.</p>
      <fieldset :disabled="busy || !own">
        <legend>Bezeichnung</legend>
        <button v-for="kind in (['ILS', 'IRLS'] as const)" :key="kind" class="btn btn-small" :class="{ on: control.kind === kind }" :aria-pressed="control.kind === kind" :title="kind === 'ILS' ? 'Integrierte Leitstelle' : 'Integrierte Regionalleitstelle'" @click="setKind(kind)">{{ kind }}</button>
      </fieldset>
    </div>
    <ul v-if="gains.length" class="gear" aria-label="Ausstattung"><li v-for="g in gains" :key="g">{{ g }}</li></ul>
    <p v-if="!game.has('dispatchCenter')" class="off" role="status">Die automatische Disposition ist gerade abgeschaltet.</p>
    <nav aria-label="Bereiche der Leitstelle"><button v-for="t in tabs" :key="t.key" class="btn btn-small" :class="{ on: tab === t.key }" :aria-pressed="tab === t.key" @click="tab = t.key">{{ t.label }}</button></nav>
    <DispatcherDesks v-if="tab === 'people'" :building="building" :editable="own" />
    <CenterRules v-else-if="tab === 'rules'" :building="building" />
    <CenterStations v-else-if="tab === 'stations'" :building="building" :editable="own" />
    <CenterStatistics v-else :building="building" />
  </section>
</template>

<style scoped>
.center { display: grid; gap: 12px; padding: 14px; }
.intro { display: flex; flex-wrap: wrap; align-items: flex-start; justify-content: space-between; gap: 12px 24px; }
.intro p { flex: 1 1 320px; max-width: 68ch; }
fieldset { display: flex; align-items: center; gap: 4px; margin: 0; padding: 0; border: 0; }
legend { float: left; margin-right: 8px; padding: 0; color: var(--text-muted); }
.on, .on:hover { border-color: var(--accent); background: var(--accent); color: #fff; }
.off { padding: 8px 10px; border-left: 3px solid var(--accent); background: var(--surface-2); }
nav { display: flex; flex-wrap: wrap; gap: 4px; }
.gear { display: flex; flex-wrap: wrap; gap: 4px; margin: 0; padding: 0; list-style: none; }
.gear li { padding: 2px 8px; border-radius: var(--radius); background: var(--surface-3); font-size: 13px; }
</style>
