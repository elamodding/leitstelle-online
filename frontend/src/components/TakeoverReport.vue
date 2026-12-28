<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { MAX_TICKET_TEXT, missingOf, reportText, takeover } from '@/lib/takeover'
import type { BuildingType } from '@/lib/types'

/** Was es im Spiel noch nicht gibt, meldet der Spieler dem Team auf Wunsch mit einem fertigen Ticket. */
const props = defineProps<{ type: BuildingType }>()
const emit = defineEmits<{ open: [] }>()
const game = useGame()
const missing = computed(() => (takeover.value ? missingOf(takeover.value) : []))
const skipped = ref<number[]>([])
const chosen = computed(() => missing.value.filter((l) => !skipped.value.includes(l.id)))
const busy = ref(false)
const nameOf = (key: string) => [...game.vehicleTypes, ...game.equipmentTypes].find((t) => t.key === key)?.shortName

async function report() {
  const plan = takeover.value
  if (!plan || busy.value) return
  busy.value = true
  const lines = chosen.value
  const thread = await game.attempt(() => api.createTicket('IDEA', `Fehlende Fahrzeuge: ${plan.name || props.type.name}`.slice(0, 100), reportText(plan, props.type.name, lines, nameOf, game.config?.version), []))
  busy.value = false
  if (thread) plan.ticket = { id: thread.ticket.id, lines: lines.map((l) => l.id) }
}
</script>

<template>
  <section v-if="takeover?.ticket" class="report" role="status">
    <h3>Danke, das Team weiß Bescheid</h3>
    <p>Dein Ticket Nr. {{ formatNumber(takeover.ticket.id) }} ist offen. Dort liest du die Antwort und kannst noch etwas ergänzen.</p>
    <button class="btn btn-small" type="button" @click="emit('open')">Ticket ansehen</button>
  </section>
  <section v-else-if="missing.length" class="report">
    <h3>Fehlt das noch im Spiel?</h3>
    <p>{{ missing.length === 1 ? 'Dieses Fahrzeug kennt' : 'Diese Fahrzeuge kennt' }} das Spiel nicht. Sollen wir für dich ein Ticket öffnen, damit das Team es sieht?</p>
    <ul><li v-for="l in missing" :key="l.id"><label><input type="checkbox" :checked="!skipped.includes(l.id)" @change="skipped = skipped.includes(l.id) ? skipped.filter((id) => id !== l.id) : [...skipped, l.id]" /> <span>{{ l.text }}</span></label></li></ul>
    <p v-if="reportText(takeover!, type.name, chosen, nameOf).length >= MAX_TICKET_TEXT" class="muted">Die Liste ist sehr lang, ins Ticket kommt nur ihr Anfang.</p>
    <button class="btn btn-small" type="button" :disabled="busy || !chosen.length" @click="report">Ja, Ticket öffnen</button>
  </section>
</template>

<style scoped>
.report { display: grid; justify-items: start; gap: 8px; padding: 12px; background: var(--surface-2); border-radius: var(--radius); }
h3, p, ul { margin: 0; }
h3 { font-size: 16px; }
ul { padding: 0; list-style: none; }
label { display: flex; align-items: start; gap: 8px; padding: 4px 0; overflow-wrap: anywhere; }
</style>
