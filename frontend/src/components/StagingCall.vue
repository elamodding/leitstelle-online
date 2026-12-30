<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatDateTime, formatDuration } from '@/lib/format'
import { gathering } from '@/lib/staging'
import BaseDialog from './BaseDialog.vue'

/** Ruft vor einer globalen Lage zum Sammeln auf. Kommt auch bei allen, die beim Öffnen des Raums nicht im Spiel waren. */
const game = useGame()
const KEY = 'stagingCalls'
const seen = ref<number[]>(JSON.parse(localStorage.getItem(KEY) ?? '[]'))
const call = computed(() => (game.me?.social || game.me?.practice || game.me?.session ? undefined : gathering([...game.stagingAreas.values()], game.now, seen.value)))

function close(id: number) {
  seen.value = [...seen.value, id].slice(-20)
  localStorage.setItem(KEY, JSON.stringify(seen.value))
}
function open(id: number, area: number) {
  close(id)
  game.dialog = { kind: 'staging', id: area }
}
</script>

<template>
  <BaseDialog v-if="call" title="Globale Großschadenslage" @close="close(call.id)">
    <template #title>
      <div class="head"><small>Alle Spieler gemeinsam</small><h2>Der Bereitstellungsraum ist offen</h2></div>
    </template>
    <div class="body">
      <p class="count"><strong>{{ formatDuration((Date.parse(call.startsAt) - game.now) / 1000) }}</strong> bis zum Beginn der globalen Großschadenslage</p>
      <p>Schicke jetzt Fahrzeuge in den Bereitstellungsraum. Dorthin fahren sie auch von weit entfernten Wachen und sind zum Beginn gleich in der Nähe.</p>
      <dl><dt>Raum</dt><dd>{{ call.area.name }}</dd><dt>Ort</dt><dd>{{ call.area.address }}</dd><dt>Beginn</dt><dd>{{ formatDateTime(call.startsAt) }} Uhr</dd></dl>
    </div>
    <template #footer>
      <button class="btn" @click="close(call.id)">Später</button>
      <button class="btn btn-primary" @click="open(call.id, call.area.id)">Bereitstellungsraum öffnen</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.head { min-width: 0; padding-left: 12px; border-left: 4px solid var(--brand-red); }
.head small { color: var(--text-muted); }
.head h2 { font-size: 22px; line-height: 1.2; }
.body { display: grid; gap: 14px; padding: 18px 20px; font-size: 16px; }
.count strong { display: block; font: 700 34px/1.1 var(--font-head); font-variant-numeric: tabular-nums; }
dl { display: grid; grid-template-columns: auto 1fr; gap: 4px 16px; margin: 0; }
dt { color: var(--text-muted); }
dd { margin: 0; overflow-wrap: anywhere; }
</style>
