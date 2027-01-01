<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { useGame } from '@/game'
import { trainingName, usefulAt } from '@/lib/staff'
import type { Building, Member } from '@/lib/types'
import { adminApi } from '../../api'
import MoreButton from '../../components/MoreButton.vue'
import { formatStamp } from '../../dates'
import { fits, usePart } from '../../lists'
import { useAdmin } from '../../store'

/** So viele nimmt der Server auf einmal an. */
const MOST = 500

/** Das Personal einer Wache: oben Ausbildungen wählen, damit viele Leute hinzufügen oder vorhandene ausbilden. */
const props = defineProps<{ userId: number; building: Building; members: Member[]; editable: boolean; firstSearch: string; previous: boolean; next: boolean }>()
const emit = defineEmits<{ close: []; changed: []; turn: [by: number] }>()
const admin = useAdmin()
const game = useGame()
const all = computed(() => admin.choices?.trainings ?? [])
const offers = computed(() => {
  const station = admin.buildingType.get(props.building.typeId)
  const types = [...(admin.choices?.vehicleTypes ?? []), ...(admin.choices?.equipmentTypes ?? [])]
  return all.value.filter((t) => usefulAt(t, station, types, all.value)).sort((a, b) => a.name.localeCompare(b.name, 'de'))
})
const having = computed(() => {
  const counts = new Map<string, number>()
  props.members.forEach((m) => m.trainings.forEach((t) => counts.set(t, (counts.get(t) ?? 0) + 1)))
  return counts
})
const space = computed(() => Math.max(0, props.building.personnelCapacity - props.building.personnel))
const most = computed(() => Math.min(MOST, space.value))

const chosen = ref<string[]>([])
const count = ref(Math.min(10, most.value))
watch(most, (max) => { if (count.value > max) count.value = max })
const amounts = computed(() => [10, 25, 50, 100].filter((n) => n < most.value))
const valid = computed(() => Number.isInteger(count.value) && count.value >= 1 && count.value <= most.value)
const withTrainings = computed(() => (!chosen.value.length ? 'ohne Ausbildung' : chosen.value.length === 1 ? 'mit 1 Ausbildung' : `mit ${chosen.value.length} Ausbildungen`))

const search = ref(props.firstSearch)
const onlyOpen = ref(false)
const names = (member: Member) => member.trainings.map((t) => trainingName(t, all.value)).join(', ')
const lacks = (m: Member) => chosen.value.some((t) => !m.trainings.includes(t) && m.course !== t)
const found = computed(() => props.members.filter((m) => (!search.value.trim() || fits(search.value, m.name, names(m))) && (!onlyOpen.value || !chosen.value.length || lacks(m))))
const { part, rest, step, more } = usePart(() => found.value, 50, () => [search.value, onlyOpen.value])
const selected = ref<number[]>([])
const marked = computed(() => props.members.filter((m) => selected.value.includes(m.id)))
const allMarked = computed(() => !!found.value.length && found.value.every((m) => selected.value.includes(m.id)))
const markAll = () => (selected.value = allMarked.value ? [] : found.value.map((m) => m.id))

const busy = ref(false)
async function hire() {
  if (!valid.value || busy.value) return
  busy.value = true
  const wanted = count.value
  if (await admin.run(`${wanted} ${wanted === 1 ? 'Person' : 'Leute'} hinzugefügt`, () => adminApi.addPersonnel(props.building.id, wanted, chosen.value))) emit('changed')
  busy.value = false
}
async function teach(people: Member[]) {
  busy.value = true
  const result = await admin.attempt(() => adminApi.teach(props.userId, chosen.value, people.map((m) => m.id)))
  busy.value = false
  if (!result) return
  game.toast(result.count ? `Neu vergebene Ausbildungen: ${result.count}` : 'Sie haben diese Ausbildungen schon.', 'success')
  selected.value = []
  emit('changed')
}
</script>

<template>
  <BaseDialog wide :title="building.name" @close="emit('close')">
    <template #title>
      <div>
        <h2>{{ building.name }}</h2>
        <p class="muted">{{ building.personnel }} von {{ building.personnelCapacity }} Leuten, {{ space }} {{ space === 1 ? 'Platz' : 'Plätze' }} frei</p>
      </div>
    </template>
    <div class="window">
      <template v-if="editable">
        <section>
          <h3>1. Ausbildungen auswählen</h3>
          <div class="chips">
            <label v-for="t in offers" :key="t.key" :class="{ on: chosen.includes(t.key) }"><input v-model="chosen" type="checkbox" :value="t.key" /> {{ t.name }} <small>{{ having.get(t.key) ?? 0 }}</small></label>
          </div>
          <p class="muted">Die Zahl zeigt, wie viele hier die Ausbildung schon haben. <button v-if="chosen.length" type="button" class="btn btn-small" @click="chosen = []">Auswahl leeren</button></p>
        </section>
        <div class="boxes">
          <form class="box" @submit.prevent="hire">
            <h3>2. Viele Leute hinzufügen</h3>
            <p v-if="!space" class="muted">Die Wache ist voll. Mehr Plätze bringt eine höhere Ausbaustufe.</p>
            <template v-else>
              <div class="actions">
                <input v-model.number="count" class="input count" type="number" min="1" :max="most" aria-label="Anzahl" />
                <button v-for="n in amounts" :key="n" type="button" class="btn btn-small" @click="count = n">{{ n }}</button>
                <button type="button" class="btn btn-small" @click="count = most">{{ most === space ? 'Alle freien Plätze' : 'Höchstzahl' }} ({{ most }})</button>
              </div>
              <button class="btn btn-primary" :disabled="busy || !valid">{{ valid ? count : '–' }} {{ count === 1 ? 'Person' : 'Leute' }} {{ withTrainings }} hinzufügen</button>
            </template>
          </form>
          <section class="box">
            <h3>Oder: vorhandene Leute ausbilden</h3>
            <p class="muted">{{ chosen.length ? 'Wer eine Ausbildung schon hat, behält sie.' : 'Wähle oben zuerst mindestens eine Ausbildung.' }}</p>
            <div class="actions">
              <button type="button" class="btn" :disabled="busy || !chosen.length || !members.length" @click="teach(members)">Alle {{ members.length }} ausbilden</button>
              <button type="button" class="btn" :disabled="busy || !chosen.length || !marked.length" @click="teach(marked)">Ausgewählte ausbilden ({{ marked.length }})</button>
            </div>
          </section>
        </div>
      </template>
      <section>
        <div class="actions">
          <h3>Personal</h3>
          <input v-if="members.length" v-model="search" class="input find" type="search" placeholder="Name oder Ausbildung" aria-label="Personal dieser Wache suchen" />
          <label v-if="editable && chosen.length" class="check"><input v-model="onlyOpen" type="checkbox" /> nur wer die Auswahl noch nicht hat</label>
        </div>
        <div v-if="found.length" class="scroll">
          <table class="table">
            <thead><tr><th v-if="editable"><input type="checkbox" :checked="allMarked" aria-label="Alle auswählen" @change="markAll" /></th><th>Name</th><th>Ausbildungen</th><th>Lehrgang</th></tr></thead>
            <tbody>
              <tr v-for="member in part" :key="member.id">
                <td v-if="editable"><input v-model="selected" type="checkbox" :value="member.id" :aria-label="`${member.name} auswählen`" /></td>
                <td>{{ member.name }}</td>
                <td>{{ names(member) || '–' }}</td>
                <td>
                  <template v-if="member.course">{{ trainingName(member.course, all) }}<template v-if="member.courseEndsAt"> bis {{ formatStamp(member.courseEndsAt) }}</template></template>
                  <template v-else>{{ member.tripVehicleId ? 'mit einem Fahrzeug unterwegs' : '–' }}</template>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="muted">{{ members.length ? 'Niemand passt zur Suche.' : 'Hier arbeitet noch niemand.' }}</p>
        <MoreButton :rest="rest" :step="step" @more="more" />
      </section>
    </div>
    <template #footer>
      <button type="button" class="btn" :disabled="!previous || busy" @click="emit('turn', -1)">Vorige Wache</button>
      <button type="button" class="btn" :disabled="!next || busy" @click="emit('turn', 1)">Nächste Wache</button>
      <button type="button" class="btn btn-primary" @click="emit('close')">Fertig</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.window { display: grid; grid-template-columns: minmax(0, 1fr); gap: 20px; padding: 16px; }
.window section, .window form { display: grid; grid-template-columns: minmax(0, 1fr); gap: 10px; align-content: start; }
.chips { display: flex; flex-wrap: wrap; gap: 6px; }
.chips label { display: inline-flex; align-items: center; gap: 6px; padding: 5px 10px; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius); cursor: pointer; }
.chips .on { border-color: var(--brand-red); color: #fff; }
.chips small { color: var(--text-muted); }
.count { width: 84px; }
.find { width: 240px; max-width: 100%; }
</style>
