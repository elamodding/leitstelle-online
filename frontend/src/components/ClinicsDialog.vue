<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { closedFor, ratingText } from '@/lib/clinic'
import { formatDuration, formatNumber } from '@/lib/format'
import type { ClinicOverview } from '@/lib/types'
import { useClinics } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import ClinicGroups from './ClinicGroups.vue'
import ClinicSection from './ClinicSection.vue'

/** Alle eigenen Kliniken und die des Verbunds im Überblick. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const clinics = useClinics()
const chosen = ref<number>()
let timer: ReturnType<typeof setInterval>
onMounted(() => {
  clinics.watched = true
  void clinics.load()
  // Wer wartet, ändert sich auch ohne Meldung.
  timer = setInterval(() => void clinics.load(), 30_000)
})
onBeforeUnmount(() => {
  clinics.watched = false
  clearInterval(timer)
})
const list = computed(() => clinics.data ?? [])
const current = computed(() => list.value.find((c) => c.id === chosen.value))
const total = (key: 'patients' | 'waiting' | 'pending') => list.value.reduce((s, c) => s + c[key], 0)
const state = (c: ClinicOverview) => [`${c.patients} in Behandlung`, c.waiting && `${c.waiting} warten`, `${c.occupied} von ${c.beds} Betten belegt`, c.trips.length && `${c.trips.length} ${c.trips.length === 1 ? 'Verlegung' : 'Verlegungen'}`].filter(Boolean).join(' · ')
</script>

<template>
  <BaseDialog :title="current?.name ?? 'Kliniken'" wide @close="emit('close')">
    <template v-if="current">
      <nav class="back"><button class="btn btn-small" @click="chosen = undefined">Alle Kliniken</button>
        <button class="btn btn-small" @click="game.dialog = { kind: 'building', id: current.id }">Gebäude öffnen</button></nav>
      <ClinicSection :id="current.id" />
    </template>
    <div v-else class="body">
      <p v-if="list.length" class="muted">Zusammen sind {{ total('patients') }} in Behandlung, {{ total('waiting') }} davon warten. Zur nächsten Abrechnung stehen {{ formatNumber(total('pending')) }} Credits an.</p>
      <p v-else class="muted">Du hast noch kein Krankenhaus.</p>
      <ClinicGroups v-if="list.length" :clinics="list" @changed="clinics.load()" />
      <ul>
        <li v-for="c in list" :key="c.id">
          <button type="button" @click="chosen = c.id">
            <span class="who"><strong>{{ c.name }}</strong><small v-if="closedFor(c.closure, game.now)" class="closed">Abgemeldet, noch {{ closedFor(c.closure, game.now) }}: {{ c.closure!.reason }}</small><small>{{ c.alliance ? 'Verbund · ' : '' }}{{ c.group ? `${c.group} · ` : '' }}{{ state(c) }}</small></span>
            <span class="rating"><b>{{ c.rating }}</b><small>Ruf, {{ ratingText(c.rating) }}</small></span>
            <span class="rating"><b>{{ formatNumber(c.pending) }}</b><small>{{ c.settleAt ? `Credits in ${formatDuration(Math.max(0, (new Date(c.settleAt).getTime() - game.now) / 1000))}` : 'Credits offen' }}</small></span>
          </button>
        </li>
      </ul>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 12px; padding: 14px 16px 18px; }
.back { display: flex; gap: 8px; padding: 12px 16px 0; }
p { margin: 0; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li button { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 18px; width: 100%; padding: 10px 14px; border: 0; border-radius: var(--radius); background: var(--surface-3); color: inherit; text-align: left; cursor: pointer; }
li button:hover { background: var(--hover); }
.who { flex: 1 1 220px; min-width: 0; overflow-wrap: anywhere; }
small { display: block; color: var(--text-muted); font-size: 12px; }
small.closed { color: #ff9d9d; }
.rating { min-width: 90px; }
.rating b { color: #fff; font-size: 18px; }
</style>
