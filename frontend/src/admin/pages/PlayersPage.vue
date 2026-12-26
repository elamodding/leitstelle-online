<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../api'
import { formatStamp, formatUntil, isActive } from '../dates'
import { useAdmin } from '../store'
import type { PlayerRow } from '../types'
import PlayerDetail from './players/PlayerDetail.vue'

const PAGE = 50
const admin = useAdmin()
const text = ref('')
/** Zuletzt abgeschickte Suche, damit Blättern nicht mit halb getippten Eingaben mischt. */
const active = ref('')
const page = ref(0)
const rows = ref<PlayerRow[]>()
let latest = 0

async function load() {
  const wanted = ++latest
  const result = await admin.attempt(() => adminApi.players(active.value, page.value))
  if (result && wanted === latest) rows.value = result
}

function search() {
  active.value = text.value.trim()
  page.value = 0
  void load()
}

function turn(step: number) {
  page.value += step
  void load()
}
onMounted(load)
// Nach der Rückkehr aus der Detailansicht können sich Zeilen geändert haben.
watch(() => admin.id, (id) => id === undefined && load())
</script>

<template>
  <PlayerDetail v-if="admin.id" :id="Number(admin.id)" :key="admin.id" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="search">
      <h1>Spieler</h1>
      <input v-model="text" class="input" type="search" placeholder="Name, E-Mail, Nummer oder IP" aria-label="Spieler suchen" />
      <button class="btn">Suchen</button>
    </form>
    <div class="scroll">
      <table class="table">
        <thead>
          <tr>
            <th>Nr.</th><th>Name</th><th>E-Mail</th><th>Rolle</th><th>Rang</th><th class="num">Credits</th><th>Verbund</th>
            <th class="num">Gebäude</th><th class="num">Fahrzeuge</th><th>Zuletzt aktiv</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id">
            <td class="muted">{{ row.id }}</td>
            <td>
              <button type="button" class="link" @click="admin.go('spieler', row.id)">{{ row.name }}</button>
              <span v-if="row.social" class="tag">Social Media</span>
              <span v-if="row.bannedUntil && isActive(row.bannedUntil)" class="tag tag-bad" :title="formatUntil(row.bannedUntil)">gesperrt</span>
            </td>
            <td>{{ row.email ?? '–' }}</td>
            <td>{{ admin.roleName(row.role) }}</td>
            <td :title="`${formatNumber(row.rankPoints)} Punkte`">{{ rankAt(admin.ranks, row.rankPoints)?.name }}</td>
            <td class="num">{{ formatNumber(row.credits) }}</td>
            <td>{{ row.alliance ?? '–' }}</td>
            <td class="num">{{ row.buildings }}</td>
            <td class="num">{{ row.vehicles }}</td>
            <td>{{ row.lastSeen ? formatStamp(row.lastSeen) : '–' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="rows && !rows.length" class="empty">Keine Spieler gefunden.</p>
    <nav class="actions" aria-label="Seiten">
      <button type="button" class="btn" :disabled="page === 0" @click="turn(-1)">Zurück</button>
      <span class="muted">Seite {{ page + 1 }}</span>
      <button type="button" class="btn" :disabled="(rows?.length ?? 0) < PAGE" @click="turn(1)">Weiter</button>
    </nav>
  </section>
</template>
