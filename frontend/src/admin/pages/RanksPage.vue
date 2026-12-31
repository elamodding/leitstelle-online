<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import SaveBar from '../components/SaveBar.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import RightBox from '../components/RightBox.vue'
import { useAdmin } from '../store'
import type { RankDraft, RankOverview } from '../types'
import { useUnsaved } from '../unsaved'

type Row = Omit<RankDraft, 'points' | 'reward'> & { key: number; points: number | ''; reward: number | '' }

const admin = useAdmin()
const rows = ref<Row[]>([])
const players = ref<Record<string, number>>({})
const loaded = ref(false)
const busy = ref(false)
const original = ref('')
const before = ref<RankOverview['ranks']>([])
let keys = 0
const content = () => JSON.stringify(rows.value.map((r) => ({ ...r, key: 0 })))
const changed = computed(() => loaded.value && content() !== original.value)
useUnsaved(() => changed.value)

const problem = computed(() => {
  const points = rows.value.map((r) => r.points)
  if (rows.value.some((r) => !r.name.trim() || !r.icon.trim())) return 'Jeder Rang braucht einen Namen und ein Symbol.'
  if (rows.value.some((r) => r.points === '' || r.reward === '' || r.points < 0 || r.reward < 0)) return 'Punkte und Prämie sind Zahlen ab 0.'
  if (new Set(points).size !== points.length) return 'Zwei Ränge haben dieselbe Punktzahl.'
  if (!points.includes(0)) return 'Der erste Rang beginnt bei 0 Punkten.'
  if (rows.value.filter((r) => r.discord).length > 60) return 'Höchstens 60 Ränge haben eine Rolle auf Discord.'
  return rows.value.length < 2 ? 'Es braucht mindestens zwei Ränge.' : ''
})

function show(value: RankOverview) {
  rows.value = value.ranks.map((r) => ({ ...r, key: ++keys }))
  before.value = value.ranks
  players.value = value.players
  original.value = content()
  loaded.value = true
  admin.patch({ ranks: value.ranks })
}
onMounted(async () => {
  const value = await admin.attempt(adminApi.ranks)
  if (value) show(value)
})

function add() {
  const last = rows.value.reduce((max, r) => Math.max(max, Number(r.points)), 0)
  rows.value.push({ key: ++keys, name: '', icon: '🎖️', color: '#90CAF9', points: last * 2 || 1000, reward: 0, discord: false })
}
const sort = () => rows.value.sort((a, b) => Number(a.points) - Number(b.points))

async function save() {
  busy.value = true
  const value = await admin.attempt(() => adminApi.saveRanks(rows.value.map((r) => ({ id: r.id, name: r.name, icon: r.icon, color: r.color, points: Number(r.points), reward: Number(r.reward), discord: r.discord })), before.value))
  busy.value = false
  if (!value) return
  show(value)
  admin.notify('Ränge gespeichert')
}
async function restore() {
  busy.value = true
  const value = await admin.attempt(adminApi.restoreRanks)
  busy.value = false
  if (!value) return
  show(value)
  admin.notify('Vorgaben wiederhergestellt')
}
</script>

<template>
  <section class="page">
    <div class="page-head">
      <PageTitle />
      <ConfirmButton v-if="admin.can('RANKS_EDIT')" title="Vorgaben wiederherstellen" text="Alle Ränge auf den Auslieferungszustand setzen? Die Punkte der Spieler bleiben." :disabled="busy" @confirm="restore">Vorgaben wiederherstellen</ConfirmButton>
    </div>
    <HelpNote>Jeder Credit aus Einsätzen und Transporten ist ein Punkt, Ausgaben ziehen nichts ab. Die Prämie gibt es einmalig beim Aufstieg. Mit Discord-Bot legt
      das Spiel zu jedem Rang mit Haken eine Rolle an und verteilt sie an alle Verknüpften. Wer einen Rang ohne Haken hat, trägt die Rolle des nächstniedrigeren mit Haken.
      Discord erlaubt höchstens 250 Rollen, und Verbünde brauchen auch welche, deshalb sind hier höchstens 60 möglich. Die Ränge des Teams stehen unter „Team und Rechte“.</HelpNote>
    <form v-if="loaded" @submit.prevent="save">
      <RightBox right="RANKS_EDIT">
    <div class="box"><div class="scroll">
        <table class="table">
          <thead><tr><th>Symbol</th><th>Name</th><th>Farbe</th><th>Ab Punkten</th><th>Prämie in Credits</th><th>Discord-Rolle</th><th class="num">Spieler</th><th /></tr></thead>
          <tbody>
            <tr v-for="(row, index) in rows" :key="row.key">
              <td><input v-model="row.icon" class="input icon" maxlength="8" :aria-label="`Symbol von ${row.name || 'neuem Rang'}`" required /></td>
              <td><input v-model="row.name" class="input name" maxlength="40" :aria-label="`Name von Rang ${index + 1}`" :style="{ borderLeft: `4px solid ${row.color}` }" required /></td>
              <td><input v-model="row.color" class="input color" type="color" :aria-label="`Farbe von ${row.name || 'neuem Rang'}`" /></td>
              <td><input v-model.number="row.points" class="input number" type="number" min="0" max="1000000000000" step="1" :aria-label="`Punkte für ${row.name || 'neuen Rang'}`" required @change="sort" /></td>
              <td><input v-model.number="row.reward" class="input number" type="number" min="0" max="100000000" step="1" :aria-label="`Prämie für ${row.name || 'neuen Rang'}`" required /></td>
              <td><input v-model="row.discord" type="checkbox" :aria-label="`Discord-Rolle für ${row.name || 'neuen Rang'}`" /></td>
              <td class="num">{{ row.id ? formatNumber(players[row.id] ?? 0) : 'neu' }}</td>
              <td><button type="button" class="btn btn-small" :disabled="rows.length <= 2" :aria-label="`${row.name || 'Neuen Rang'} entfernen`" @click="rows.splice(index, 1)">Entfernen</button></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <SaveBar :changed="changed" :busy="busy" :problem="changed ? problem : ''" @discard="show({ ranks: before, players })">
      <button type="button" class="btn" :disabled="busy || rows.length >= 100" @click="add">Rang hinzufügen</button>
    </SaveBar>
      </RightBox>
    </form>
  </section>
</template>

<style scoped>
form { display: grid; gap: 14px; }
.icon { width: 56px; text-align: center; font-size: 18px; }
.name { min-width: 180px; }
.color { width: 48px; height: 34px; padding: 3px; }
.number { width: 150px; }
</style>
