<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { GOAL_KINDS, GRANT_STATE } from '@/lib/alliance'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { AllianceFunds, AllianceProject, ProjectKind, VehicleGrant, WeeklyGoal } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'

/** Projekte, Zuschüsse und Wochenziele eines Verbunds. */
const props = defineProps<{ id: number }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const data = ref<AllianceFunds>()
const stages = reactive<Partial<Record<ProjectKind, number>>>({})

async function load() {
  const found = await admin.attempt(() => adminApi.allianceFunds(props.id))
  if (!found) return
  data.value = found
  for (const p of found.projects) stages[p.kind] = p.stage
}
onMounted(load)

async function change(done: string, action: () => Promise<unknown>) {
  if (!await admin.run(done, action)) return
  await load()
  emit('changed')
}
const saveStage = (p: AllianceProject) => confirm(`${p.label} auf Stufe ${stages[p.kind]} setzen? Das gilt sofort für alle Mitglieder.`)
  && change('Stufe gespeichert.', () => adminApi.setProjectStage(props.id, p.kind, stages[p.kind]!))
const endGrant = (g: VehicleGrant) => confirm(`Zuschuss für ${g.name} beenden? Zugesagtes Geld geht zurück in die Kasse.`)
  && change('Zuschuss beendet.', () => adminApi.cancelGrant(props.id, g.id))
const endGoal = (g: WeeklyGoal) => confirm('Wochenziel abbrechen? Die Prämie geht zurück in die Kasse.')
  && change('Wochenziel beendet.', () => adminApi.cancelGoal(props.id, g.id))
</script>

<template>
  <div v-if="data" class="boxes">
    <section class="box full">
      <h2>Verbandsprojekte</h2>
      <div class="scroll">
        <table class="table">
          <thead><tr><th>Projekt</th><th>Wirkung</th><th class="num">Eingezahlt</th><th class="num">Nächste Stufe</th><th>Stufe</th></tr></thead>
          <tbody>
            <tr v-for="p in data.projects" :key="p.kind">
              <td>{{ p.label }}</td>
              <td>{{ p.effect }}, +{{ formatNumber(p.percent) }} %</td>
              <td class="num">{{ formatNumber(p.paid) }}</td>
              <td class="num">{{ p.price === undefined ? 'fertig' : formatNumber(p.price) }}</td>
              <td>
                <form v-if="admin.can('ALLIANCES_MONEY')" class="actions" @submit.prevent="saveStage(p)">
                  <input v-model.number="stages[p.kind]" class="input stage" type="number" min="0" max="20" required :aria-label="`Stufe von ${p.label}`" />
                  <button class="btn btn-small" :disabled="stages[p.kind] === p.stage">Setzen</button>
                </form>
                <template v-else>{{ p.stage }}</template>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="muted">Preise, Wirkung und Zahl der Stufen stehen in den Spieleinstellungen unter „Verbünde“.</p>
    </section>
    <section class="box full">
      <h2>Wochenziele</h2>
      <p v-if="!data.goals.length" class="empty">Noch keins.</p>
      <div v-for="g in data.goals" :key="g.id">
        <p><strong>{{ g.label }}</strong>, {{ g.state === 'RUNNING' ? 'läuft bis' : 'beendet' }} {{ formatDateTime(g.endsAt) }}: {{ formatNumber(g.pool) }} Credits für {{ g.places }} {{ g.places === 1 ? 'Platz' : 'Plätze' }}, ab {{ formatNumber(g.minimum) }} {{ GOAL_KINDS[g.kind].unit }}.
          <button v-if="g.state === 'RUNNING' && admin.can('ALLIANCES_MONEY')" type="button" class="btn btn-small" @click="endGoal(g)">Abbrechen</button></p>
        <ul v-if="g.standings.length"><li v-for="s in g.standings" :key="s.userId"><button v-if="admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', s.userId)">{{ s.name }}</button><template v-else>{{ s.name }}</template>: {{ formatNumber(s.count) }}{{ s.place ? `, Platz ${s.place}, ${formatNumber(s.amount)} Credits` : '' }}</li></ul>
      </div>
    </section>
    <section class="box full">
      <h2>Zuschüsse</h2>
      <p class="muted">Startpaket für neue Mitglieder: {{ data.starter ? `${formatNumber(data.starter)} Credits` : 'keins' }}</p>
      <p v-if="!data.grants.length" class="empty">Noch kein Antrag.</p>
      <div v-else class="scroll">
        <table class="table">
          <thead><tr><th>Gestellt</th><th>Spieler</th><th>Fahrzeug</th><th class="num">Credits</th><th>Begründung</th><th>Stand</th><th></th></tr></thead>
          <tbody>
            <tr v-for="g in data.grants" :key="g.id">
              <td>{{ formatDateTime(g.createdAt) }}</td>
              <td><button v-if="admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', g.userId)">{{ g.name }}</button><template v-else>{{ g.name }}</template></td>
              <td>{{ g.vehicle }}</td>
              <td class="num">{{ formatNumber(g.amount) }}</td>
              <td class="text">{{ g.reason || '–' }}</td>
              <td>{{ GRANT_STATE[g.state] }}{{ g.decidedBy ? `, ${g.decidedBy}` : '' }}</td>
              <td><button v-if="(g.state === 'OPEN' || g.state === 'APPROVED') && admin.can('ALLIANCES_MONEY')" type="button" class="btn btn-small" @click="endGrant(g)">Beenden</button></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>

<style scoped>
.full { grid-column: 1 / -1; }
.stage { width: 80px; }
</style>
