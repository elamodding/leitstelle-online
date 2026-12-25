<script setup lang="ts">
import { useGame } from '@/game'
import type { PlayerSettings } from '@/lib/types'

/** Fragen zur Spielweise, beim ersten Start und in den Einstellungen. */
const calls = defineModel<PlayerSettings['calls']>('calls', { required: true })
const reports = defineModel<boolean>('reports', { required: true })
const game = useGame()
const CALLS = [
  { value: 'ALL', label: 'Ich nehme alle Notrufe selbst an', text: 'Es klingelt, du hebst ab, fragst den Anrufer aus, führst das Protokoll und vergibst das Stichwort.' },
  { value: 'SOME', label: 'Gemischt', text: 'Ein Teil klingelt bei dir, der Rest erscheint fertig in der Einsatzliste.' },
  { value: 'NONE', label: 'Einsätze ploppen einfach auf', text: 'Jeder Einsatz steht sofort mit Stichwort und Adresse in der Liste.' },
] as const
const REPORTS = [
  { value: true, label: 'Rückmeldung bei jedem Einsatz', text: 'Auch ein einzelnes HLF drückt die 5 und schildert dir nach „Kommen“ die Lage.' },
  { value: false, label: 'Nur vor Transporten', text: 'Die 5 kommt nur, wenn du ein Ziel wählen musst, zum Beispiel ein Krankenhaus für den RTW.' },
]
</script>

<template>
  <fieldset v-if="game.has('emergencyCalls')">
    <legend>Wie kommen neue Einsätze zu dir?</legend>
    <label v-for="option in CALLS" :key="option.value" class="option">
      <input v-model="calls" type="radio" name="calls" :value="option.value" />
      <span>{{ option.label }}<small class="muted">{{ option.text }}</small></span>
    </label>
  </fieldset>
  <fieldset>
    <legend>Wann melden sich Fahrzeuge mit Status 5 (Sprechwunsch)?</legend>
    <label v-for="option in REPORTS" :key="option.label" class="option">
      <input v-model="reports" type="radio" name="reports" :value="option.value" />
      <span>{{ option.label }}<small class="muted">{{ option.text }}</small></span>
    </label>
  </fieldset>
</template>

<style scoped>
fieldset { display: grid; gap: 6px; margin: 0; padding: 0; border: 0; }
legend { margin-bottom: 6px; padding: 0; font-weight: 600; }
.option { display: flex; gap: 10px; align-items: flex-start; padding: 8px 10px; border: 1px solid var(--line); border-radius: var(--radius); cursor: pointer; }
.option:has(:checked) { border-color: var(--brand-red); background: var(--surface-2); }
.option input { margin-top: 3px; }
small { display: block; }
</style>
