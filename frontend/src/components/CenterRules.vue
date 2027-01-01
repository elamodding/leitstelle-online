<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { ORG_KEYS, ORG_NAMES } from '@/lib/orgs'
import type { Building, ControlMode, ControlRules, Org } from '@/lib/types'

/** Vorgaben, was eine Leitstelle übernimmt. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const busy = ref(false)
const saved = computed(() => props.building.control!.rules)
const copy = (): ControlRules => ({ ...saved.value, orgs: [...saved.value.orgs] })
const rules = ref(copy())
const text = (r: ControlRules) => JSON.stringify([r.mode, r.waitMinutes, [...r.orgs].sort(), r.reserve, r.maxKm, r.minCredits, r.newMissions, r.cover])
const dirty = computed(() => text(rules.value) !== text(saved.value))
// Kommt währenddessen eine andere Änderung am Gebäude an, bleibt die eigene Eingabe stehen.
watch(() => text(saved.value), () => { rules.value = copy() })

const MODES: Record<ControlMode, [string, string]> = {
  AWAY: ['Nur wenn ich weg bin', 'Bist du im Spiel, alarmierst du selbst und beantwortest die Sprechwünsche.'],
  ANSWER: ['Sprechwünsche immer', 'Bist du im Spiel, beantworten sie die Sprechwünsche deiner Wachen. Alarmieren tust du selbst.'],
  ALWAYS: ['Immer mithelfen', 'Bist du im Spiel, übernehmen sie auch Einsätze, um die du dich länger nicht kümmerst.'],
}
const orgs = computed(() => ORG_KEYS.filter((o) => rules.value.orgs.includes(o) || [...game.buildings.values()].some((b) => b.userId === props.building.userId && game.buildingType.get(b.typeId)?.org === o)))
function toggle(org: Org) {
  const now = rules.value.orgs.length ? rules.value.orgs : [...orgs.value]
  const next = now.includes(org) ? now.filter((o) => o !== org) : [...now, org]
  // Alle angekreuzt heißt: keine Einschränkung, auch nicht für später gebaute Wachen.
  if (next.length) rules.value.orgs = orgs.value.every((o) => next.includes(o)) ? [] : next
}
async function save() {
  busy.value = true
  const result = await game.attempt(() => api.setControlRules(props.building.id, rules.value))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
</script>

<template>
  <form @submit.prevent="save">
    <fieldset>
      <legend>Wann arbeiten sie?</legend>
      <label v-for="(m, key) in MODES" :key="key" class="choice"><input v-model="rules.mode" type="radio" name="mode" :value="key" /><span><strong>{{ m[0] }}</strong><small>{{ m[1] }}</small></span></label>
      <label v-if="rules.mode === 'ALWAYS'" class="line">So lange lassen sie dir Zeit <input v-model.number="rules.waitMinutes" class="input" type="number" min="1" max="60" required /> Minuten</label>
    </fieldset>
    <fieldset>
      <legend>Welche Einsätze?</legend>
      <div class="orgs"><label v-for="o in orgs" :key="o"><input type="checkbox" :checked="!rules.orgs.length || rules.orgs.includes(o)" @change="toggle(o); ($event.target as HTMLInputElement).checked = !rules.orgs.length || rules.orgs.includes(o)" /> {{ ORG_NAMES[o] }}</label></div>
      <label class="line">Nur ab <input v-model.number="rules.minCredits" class="input" type="number" min="0" max="1000000" step="100" required /> Credits (0 = alle)</label>
      <label class="line"><input v-model="rules.newMissions" type="checkbox" /> Ist nichts zu tun, dürfen neue Einsätze entstehen</label>
    </fieldset>
    <fieldset>
      <legend>Welche Fahrzeuge?</legend>
      <label class="line"><input v-model.number="rules.reserve" class="input" type="number" min="0" max="20" required /> <span>freie Fahrzeuge bleiben je Wache zurück</span></label>
      <label class="line"><input v-model.number="rules.maxKm" class="input" type="number" min="0" max="500" required /> <span>km Luftlinie höchstens (0 = beliebig weit)</span></label>
      <label v-if="game.has('stationCover')" class="line"><input v-model="rules.cover" type="checkbox" /> <span>Leere Wachen mit einem Fahrzeug aus der Nachbarschaft besetzen</span></label>
      <small>Braucht ein laufender Einsatz Verstärkung, schicken sie auch die zurückgehaltenen Fahrzeuge.</small>
    </fieldset>
    <p><button class="btn btn-primary" :disabled="busy || !dirty">Regeln speichern</button> <button v-if="dirty" type="button" class="btn" @click="rules = copy()">Verwerfen</button></p>
  </form>
</template>

<style scoped>
form { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 320px), 1fr)); gap: 10px; }
fieldset { display: grid; align-content: start; gap: 8px; margin: 0; padding: 12px; border: 0; background: var(--surface-2); }
legend { float: left; padding: 0; font-weight: 600; }
form p { grid-column: 1 / -1; margin: 0; }
.choice { display: flex; align-items: flex-start; gap: 8px; cursor: pointer; }
.choice input { margin-top: 4px; }
small { display: block; color: var(--text-muted); }
.line { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
.line span { flex: 1 1 140px; }
.line .input { width: 92px; }
.orgs { display: flex; flex-wrap: wrap; gap: 6px 14px; }
</style>
