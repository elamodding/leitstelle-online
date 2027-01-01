<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { centerOf, centersOf, standInOf } from '@/lib/dispatchers'
import type { Building } from '@/lib/types'

/** Wachen, um die sich eine Leitstelle kümmert, und die Zuordnung mehrerer Wachen auf einmal. */
const props = defineProps<{ building: Building; editable: boolean }>()
const game = useGame()
const busy = ref(false)
const open = ref(false)
const query = ref('')
const picked = ref(new Set<number>())

const centers = computed(() => centersOf(game.buildings.values(), props.building.userId))
const stations = computed(() => [...game.buildings.values()].filter((b) => b.userId === props.building.userId && b.slots > 0)
  .map((station) => ({ station, center: centerOf(station, centers.value)!, standIn: standInOf(station, centers.value, game.now), fixed: centers.value.some((c) => c.id === station.centerId) }))
  .sort((a, b) => a.station.name.localeCompare(b.station.name, 'de')))
const mine = computed(() => stations.value.filter((s) => s.center.id === props.building.id))
/** Wachen anderer Leitstellen, um die man sich hier vorübergehend kümmert, und eigene, um die sich gerade andere kümmern. */
const covering = computed(() => stations.value.filter((s) => s.standIn?.id === props.building.id))
const covered = computed(() => mine.value.filter((s) => s.standIn))
const helpers = computed(() => [...new Map(covered.value.map((s) => [s.standIn!.id, `„${s.standIn!.name}“`])).values()])
const shown = computed(() => {
  const words = query.value.toLowerCase().split(/\s+/).filter(Boolean)
  return stations.value.filter((s) => words.every((w) => `${s.station.name} ${s.station.place} ${game.buildingType.get(s.station.typeId)?.name}`.toLowerCase().includes(w)))
})
const all = computed(() => shown.value.length > 0 && shown.value.every((s) => picked.value.has(s.station.id)))

function toggle(id: number) {
  if (!picked.value.delete(id)) picked.value.add(id)
}
function toggleAll() {
  const remove = all.value
  shown.value.forEach((s) => (remove ? picked.value.delete(s.station.id) : picked.value.add(s.station.id)))
}
async function assign(centerId?: number) {
  busy.value = true
  const changed = await game.attempt(() => api.assignCenter([...picked.value], centerId))
  busy.value = false
  if (!changed) return
  changed.forEach((b) => game.buildings.set(b.id, b))
  picked.value.clear()
}
</script>

<template>
  <section class="stations">
    <h3>Zugeordnete Wachen <span class="muted">{{ mine.length }} von {{ stations.length }}</span></h3>
    <p v-if="stations.length && !mine.length && !covering.length" class="warn" role="status">Dieser Leitstelle ist keine Wache zugeordnet, ihre Disponenten haben also nichts zu tun.</p>
    <p v-else class="muted">Die Disponenten hier alarmieren nur Fahrzeuge dieser Wachen.<template v-if="centers.length > 1"> Ohne Festlegung gehört jede Wache zur nächsten Leitstelle, auch zu einer gerade erst gebauten.</template></p>
    <p v-if="covered.length" class="warn" role="status">Hier ist noch niemand fertig ausgebildet. Bis dahin {{ helpers.length > 1 ? 'kümmern' : 'kümmert' }} sich {{ helpers.join(' und ') }} um die automatisch zugeordneten Wachen.</p>
    <p v-if="covering.length" class="muted">Vertritt gerade auch {{ covering.length === 1 ? 'eine Wache' : `${covering.length} Wachen` }} anderer Leitstellen, bis dort jemand fertig ausgebildet ist.</p>
    <button v-if="editable && centers.length > 1" class="btn btn-small" :aria-expanded="open" @click="open = !open">{{ open ? 'Zuordnung schließen' : 'Wachen zuordnen' }}</button>
    <template v-if="open && centers.length > 1">
      <input v-if="stations.length > 8" v-model="query" class="input" type="search" placeholder="Wache suchen" aria-label="Wache suchen" />
      <div class="list">
        <table class="table">
          <thead><tr><th><input type="checkbox" :checked="all" aria-label="Alle auswählen" @change="toggleAll" /></th><th>Wache</th><th>Leitstelle</th></tr></thead>
          <tbody>
            <tr v-for="s in shown" :key="s.station.id" @click="toggle(s.station.id)">
              <td><input type="checkbox" :checked="picked.has(s.station.id)" :aria-label="s.station.name" @click.stop @change="toggle(s.station.id)" /></td>
              <td>{{ s.station.name }}<small class="muted">{{ s.station.place }}</small></td>
              <td :class="{ here: s.center.id === building.id }">{{ s.center.name }}<small v-if="!s.fixed" class="muted">automatisch</small></td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="actions">
        <button class="btn btn-primary" :disabled="busy || !picked.size" @click="assign(building.id)">{{ picked.size ? `${picked.size} hier zuordnen` : 'Hier zuordnen' }}</button>
        <button class="btn" :disabled="busy || !picked.size" @click="assign()">Automatisch zuordnen</button>
      </p>
    </template>
  </section>
</template>

<style scoped>
.stations { display: grid; gap: 8px; justify-items: start; }
h3 { margin-top: 6px; font-size: 15px; }
h3 .muted { margin-left: 6px; font: 400 13px var(--font-body); }
.warn { padding: 8px 10px; border-left: 3px solid var(--accent); background: var(--surface-2); }
.list { width: 100%; max-height: 320px; overflow: auto; }
tbody tr { cursor: pointer; }
td:first-child, th:first-child { width: 36px; }
small { display: block; }
.here { font-weight: 600; }
.actions { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
