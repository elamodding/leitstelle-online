<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { formatDate, formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { AllianceRow } from '../types'
import AdList from './alliances/AdList.vue'
import AllianceDetail from './alliances/AllianceDetail.vue'
import CreateAlliance from './alliances/CreateAlliance.vue'

/** Zeilen je Seite, wie in AllianceAdminService.list. */
const PAGE_SIZE = 50
const admin = useAdmin()
const rows = ref<AllianceRow[]>()
const search = ref('')
const page = ref(0)
const creating = ref(false)
/** Zuletzt abgeschickte Suche, damit Blättern nicht halb getippte Suchen mischt. */
let query = ''

async function load(next = page.value) {
  const found = await admin.attempt(() => adminApi.alliances(query, next))
  if (!found) return
  rows.value = found
  page.value = next
}

function submit() {
  query = search.value
  void load(0)
}

onMounted(load)
watch(() => admin.id, (id) => id === undefined && load())
</script>

<template>
  <AllianceDetail v-if="admin.id" :id="Number(admin.id)" :key="admin.id" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="submit">
      <h1>Verbünde</h1>
      <input v-model="search" class="input" type="search" placeholder="Name, Kürzel oder Nummer" aria-label="Verbünde durchsuchen" />
      <button class="btn">Suchen</button>
      <button type="button" class="btn btn-primary" @click="creating = true">Verbund anlegen</button>
    </form>
    <div class="scroll">
      <table class="table">
        <thead>
          <tr>
            <th>Name</th><th>Kürzel</th><th>Leitung</th><th class="num">Mitglieder</th><th class="num">Aktiv (7 Tage)</th>
            <th class="num">Kasse</th><th class="num">Abgabe</th><th class="num">Offene Einsätze</th><th>Gegründet</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id">
            <td><button type="button" class="link" @click="admin.go('verbuende', row.id)">{{ row.name }}</button></td>
            <td>{{ row.tag }}</td>
            <td>{{ row.leader ?? '–' }}</td>
            <td class="num">{{ row.members }}</td>
            <td class="num">{{ row.activeMembers }}</td>
            <td class="num">{{ formatNumber(row.treasury) }}</td>
            <td class="num">{{ row.taxPercent }} %</td>
            <td class="num">{{ row.openMissions }}</td>
            <td>{{ formatDate(row.createdAt) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="rows && !rows.length" class="empty">Keine Verbünde gefunden.</p>
    <div class="actions">
      <button type="button" class="btn" :disabled="page === 0" @click="load(page - 1)">Vorherige Seite</button>
      <span class="muted">Seite {{ page + 1 }}</span>
      <button type="button" class="btn" :disabled="(rows?.length ?? 0) < PAGE_SIZE" @click="load(page + 1)">Nächste Seite</button>
    </div>
    <AdList />
    <CreateAlliance v-if="creating" @close="creating = false" />
  </section>
</template>
