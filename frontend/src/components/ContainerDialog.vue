<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { pictureOf } from '@/lib/graphics'
import { formatDateTime, formatDuration } from '@/lib/format'
import BaseDialog from './BaseDialog.vue'
import FmsBadge from './FmsBadge.vue'
import PackPicture from './PackPicture.vue'

/** Ein abgesetzter Abrollbehälter: wo er steht und welches Fahrzeug ihn abholt. */
const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()

const container = computed(() => game.containers.get(props.id))
watch(() => !container.value, (gone) => gone && emit('close'), { immediate: true })
const type = computed(() => game.equipmentType.get(container.value?.typeId ?? 0))
const picture = computed(() => game.me && container.value && pictureOf(game.looks.equipment(game.me.id, container.value.buildingId, type.value?.key)))
const modules = computed(() => (container.value?.modules ?? []).map((id) => game.equipmentType.get(id)?.shortName ?? '').join(', '))
const mission = computed(() => game.missions.get(container.value?.missionId ?? 0))
const station = computed(() => game.buildings.get(container.value?.buildingId ?? 0))
const fetcher = computed(() => game.vehicles.get(container.value?.fetchedBy ?? 0))
const left = computed(() => (fetcher.value?.arriveAt ? (new Date(fetcher.value.arriveAt).getTime() - game.now) / 1000 : 0))

/** Fahrzeit in Sekunden je geeignetem freien Fahrzeug, vom Server. */
const times = ref<Record<number, number>>()
const failed = ref(false)
const rows = computed(() => Object.entries(times.value ?? {}).flatMap(([id, seconds]) => {
  const vehicle = game.vehicles.get(Number(id))
  return vehicle ? [{ vehicle, seconds }] : []
}).sort((a, b) => a.seconds - b.seconds))
async function load() {
  failed.value = false
  times.value = await api.containerFetchers(props.id).catch(() => undefined)
  failed.value = !times.value
}
onMounted(load)

const busy = ref(false)
async function fetchWith(vehicleId: number) {
  busy.value = true
  const result = await game.attempt(() => api.fetchContainer(props.id, vehicleId))
  busy.value = false
  if (result?.sent) game.toast(`${game.vehicles.get(vehicleId)?.callsign ?? 'Das Fahrzeug'} holt ${type.value?.shortName ?? 'den Abrollbehälter'} ab.`, 'success')
  else if (result) game.toast('Es kamen zu wenige Freiwillige für die Fahrt.')
  if (!result?.sent) await load()
}
function show() {
  if (container.value) game.focusOn(container.value.lat, container.value.lon)
  emit('close')
}
</script>

<template>
  <BaseDialog v-if="container && type" :title="type.name" @close="emit('close')">
    <div class="body">
      <div class="head">
        <PackPicture v-if="picture" class="look" :picture="picture" :height="140" />
        <p>Steht seit {{ formatDateTime(container.droppedAt) }} an der Einsatzstelle {{ container.address }}. Er gehört zu {{ station?.name }}.<template v-if="modules"> Darauf: {{ modules }}.</template></p>
        <button class="btn btn-small" @click="show">Auf der Karte zeigen</button>
        <button v-if="mission" class="btn btn-small" @click="game.dialog = { kind: 'mission', id: mission.id }">Zum Einsatz „{{ mission.keyword }}“</button>
      </div>
      <p v-if="mission" class="muted">Der Einsatz läuft noch. Solange deine Kräfte vor Ort sind, zählt der Abrollbehälter dort mit.</p>

      <p v-if="fetcher" class="coming"><FmsBadge :status="game.statusOf(fetcher)" /> <span><button class="link" @click="game.dialog = { kind: 'vehicle', id: fetcher.id }">{{ fetcher.callsign }}</button> holt ihn ab{{ left > 0 ? `, noch ${formatDuration(left)}` : '' }}.</span></p>
      <section v-else>
        <h3>Abholen lassen</h3>
        <ul v-if="rows.length">
          <li v-for="{ vehicle, seconds } in rows" :key="vehicle.id">
            <FmsBadge :status="game.statusOf(vehicle)" />
            <span class="words"><strong>{{ vehicle.callsign }}</strong><small class="muted">{{ game.typeOf(vehicle)?.shortName }} · Fahrzeit {{ formatDuration(seconds) }}</small></span>
            <button class="btn btn-small btn-primary" :disabled="busy" :aria-label="`${vehicle.callsign} zum Abholen schicken`" @click="fetchWith(vehicle.id)">Abholen</button>
          </li>
        </ul>
        <p v-else-if="failed">Die Fahrzeuge ließen sich nicht laden. <button class="btn btn-small" @click="load">Noch einmal</button></p>
        <p v-else-if="!times" class="muted">Suche freie Fahrzeuge …</p>
        <p v-else>Gerade ist kein passendes Fahrzeug frei. Es muss zu {{ station?.name }} gehören und darf keinen Abrollbehälter tragen. <button class="btn btn-small" @click="load">Neu suchen</button></p>
      </section>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 16px; padding: 16px; }
section { display: grid; gap: 8px; }
h3, p { margin: 0; }
.head { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.head p { flex: 1 1 100%; }
.look { margin-inline: auto; }
.coming { display: flex; align-items: center; gap: 10px; }
ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--line); border-radius: var(--radius); }
li { display: flex; align-items: center; gap: 10px; padding: 8px 10px; }
li + li { border-top: 1px solid var(--line); }
.words { display: grid; flex: 1; min-width: 0; overflow-wrap: anywhere; }
</style>
