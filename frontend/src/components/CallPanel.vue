<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { QUESTIONS } from '@/lib/call'
import type { CallQuestion, EmergencyCall } from '@/lib/types'
import CallTranscript from './CallTranscript.vue'
import OrgIcon from './OrgIcon.vue'

/** Laufender Notruf: Fragen stellen und dann ein Stichwort vergeben. */
const props = defineProps<{ missionId: number; call: EmergencyCall }>()
const game = useGame()
const busy = ref(false)
const panel = useTemplateRef<HTMLElement>('panel')
const choices = useTemplateRef<HTMLElement>('choices')
const asked = computed(() => new Set(props.call.answers.map((a) => a.question)))
const located = computed(() => asked.value.has('LOCATION'))

const hint = computed(() => {
  const bonus = Math.round(game.limits.callBonus * 100)
  return `${bonus ? `Das richtige Stichwort bringt ${bonus} % mehr Credits. ` : ''}Was wirklich los ist, zeigt sich erst vor Ort.`
})

async function run(action: () => Promise<unknown>) {
  if (busy.value) return
  busy.value = true
  await game.attempt(action)
  busy.value = false
  // Der gedrückte Knopf ist jetzt gesperrt und hat den Fokus verloren. Weiter geht es bei der nächsten Frage, aber
  // nie bei einem Stichwort: Gehaltenes Enter würde sonst den Notruf einstufen.
  await nextTick()
  if (document.activeElement !== document.body) return
  const next = panel.value?.querySelector<HTMLElement>('.buttons button:enabled') ?? choices.value
  next?.focus()
}
const ask = (question: CallQuestion) => run(() => api.askCaller(props.missionId, question))
const classify = (key: string) => run(() => api.classifyCall(props.missionId, key))
</script>

<template>
  <div ref="panel" class="call">
    <section>
      <h3>Gespräch</h3>
      <CallTranscript :call="call" />
      <h3>Fragen</h3>
      <div class="buttons">
        <button v-for="q in QUESTIONS" :key="q.key" class="btn" :class="{ 'btn-primary': q.key === 'LOCATION' && !located }" :disabled="busy || asked.has(q.key)" @click="ask(q.key)">{{ q.label }}</button>
      </div>
    </section>
    <section>
      <h3>Einsatzstichwort vergeben</h3>
      <p class="muted">{{ located ? hint : 'Frage zuerst nach dem Notfallort, ohne ihn kann niemand ausrücken.' }}</p>
      <div ref="choices" class="choices" tabindex="-1" role="group" aria-label="Einsatzstichwort">
        <button v-for="option in call.options" :key="option.key" class="btn choice" :disabled="busy || !located" @click="classify(option.key)">
          <OrgIcon :org="option.org" /> {{ option.keyword }}
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.call { display: grid; grid-template-columns: 1fr 1fr; gap: 20px; padding: 12px; }
section { min-width: 0; }
h3 { margin: 16px 0 8px; font-size: 15px; }
section > h3:first-child { margin-top: 0; }
.buttons { display: flex; flex-wrap: wrap; gap: 6px; }
.choices { outline: none; display: grid; gap: 6px; margin-top: 10px; }
.choice { display: flex; align-items: center; gap: 8px; padding: 8px 10px; text-align: left; white-space: normal; }
@media (max-width: 900px) { .call { grid-template-columns: 1fr; } }
</style>
