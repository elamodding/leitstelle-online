<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useClinics } from '@/lists'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { ageText, usable } from '@/lib/persons'
import type { TransportDestination, TransportOptions } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import DestinationTable from './DestinationTable.vue'
import SeverityTag from './SeverityTag.vue'

/** Sprechwunsch bearbeiten: Krankenhaus oder Zelle wählen. */
const props = defineProps<{ vehicleId: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const clinics = useClinics()
const options = ref<TransportOptions>()
const failed = ref(false)
const busy = ref(false)

const vehicle = computed(() => game.findVehicle(props.vehicleId))
const patient = computed(() => options.value?.person.kind !== 'PRISONER')
const wanted = computed(() => [...new Set(options.value?.persons.map((p) => p.department).filter(Boolean))].join(', '))
const place = computed(() => (patient.value ? 'Betten' : 'Zellen'))
/** Nur Leichtverletzte: Das kann die Besatzung künftig allein entscheiden. */
const light = computed(() => !!vehicle.value && game.isMine(vehicle.value) && patient.value && !!options.value?.persons.every((p) => p.severity === 3 || !p.condition))
const autoTransport = () => game.changeSettings({ autoTransport: !game.me?.settings.autoTransport })

async function load() {
  failed.value = false
  const result = await game.attempt(() => api.transportOptions(props.vehicleId))
  if (result) options.value = result
  else failed.value = true
}
onMounted(load)

// Belegung und Ausbau ändern sich, während das Fenster offen ist.
const occupancy = computed(() =>
  [...game.buildings.values()].filter((b) => (patient.value ? b.beds : b.cells))
    .map((b) => `${b.id}:${b.occupied}:${b.extensions.length}`).join(),
)
const reload = () => options.value && !busy.value && vehicle.value?.status === 5 && void load()
watch(occupancy, reload)
// Abmeldungen und die Belegung der Bereiche. In einer vollen Klinik ändert sich ständig etwas.
let timer: ReturnType<typeof setTimeout> | undefined
watch(() => options.value?.destinations.map((d) => clinics.changes[d.buildingId]).join(), () => {
  timer ??= setTimeout(() => {
    timer = undefined
    reload()
  }, 1500)
})
onUnmounted(() => clearTimeout(timer))
// Zurückgerufen oder in einem anderen Tab erledigt.
watch(() => vehicle.value?.status, (status) => status !== 5 && !busy.value && emit('close'))

const send = (destination: TransportDestination) => answer(() => api.transport(props.vehicleId, destination.buildingId, !!destination.closure))
async function answer(action: () => Promise<void>) {
  busy.value = true
  const done = await game.attempt(async () => {
    await action()
    return true
  })
  busy.value = false
  if (done) emit('close')
  else void load()
}
</script>

<template>
  <BaseDialog title="Sprechwunsch bearbeiten" @close="emit('close')">
    <div class="body">
      <p v-if="options" class="person">
        <strong>{{ vehicle?.callsign }}</strong> fragt nach dem Ziel für
        <template v-if="options.persons.length > 1">
          <strong>{{ options.persons.length }} {{ patient ? 'Patienten' : 'Gefangene' }}</strong><template v-if="wanted">, benötigt wird {{ wanted }}</template>.
          Wer am Ziel keinen Platz findet, bleibt an der Einsatzstelle.
        </template>
        <template v-else><SeverityTag :person="options.person" /> <strong>{{ options.person.name }}</strong><template v-if="options.person.age !== undefined"> ({{ ageText(options.person.age) }})</template><template v-if="options.person.condition">, {{ options.person.condition }}</template><template v-if="wanted">, benötigt wird {{ wanted }}</template>.</template>
      </p>
      <p v-if="options?.escort" class="person">Wegen der schweren Verletzungen begleitet <strong>{{ options.escort }}</strong> den Transport und ist nach der Übergabe wieder frei.</p>
      <p v-if="options?.persons.some((p) => p.rendezvous)" class="person">Der Notarzt ist noch nicht da. Er kommt dem Rettungswagen entgegen und steigt unterwegs zu, die Fahrt dauert deshalb etwas länger als hier angegeben.</p>
      <p v-if="failed && !options" class="empty">Die Ziele konnten nicht geladen werden. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
      <p v-else-if="!options" class="empty">Ziele und Fahrzeiten werden geladen …</p>
      <ul v-if="options?.posts.length" class="posts">
        <li v-for="post in options.posts" :key="post.vehicleId">
          <span><strong>Behandlungsplatz an der Einsatzstelle</strong><small class="muted">{{ post.callsign }}{{ post.own ? '' : ' (anderer Spieler)' }} · {{ post.free }} von {{ post.places }} Plätzen frei · {{ formatNumber(post.credits) }} Credits. Ohne Fahrt, das Fahrzeug ist sofort wieder frei</small></span>
          <button class="btn btn-small btn-primary" :disabled="busy || !post.free" @click="answer(() => api.transportToPost(vehicleId, post.vehicleId))">Hier übergeben</button>
        </li>
      </ul>
      <template v-if="options?.destinations.length">
        <DestinationTable :destinations="options.destinations" :patient="patient" :busy="busy" @choose="send" />
        <p v-if="!options.destinations.some(usable)" class="empty">Alles belegt. {{ place }} werden nach einiger Zeit wieder frei.</p>
        <p v-else-if="patient && !options.destinations.some((d) => d.suitable)" class="hint">
          Keines dieser Krankenhäuser hat diese Fachabteilung. Du kannst sie in den Details deines Krankenhauses ausbauen.
        </p>
      </template>
      <label v-if="options && light" class="auto"><input type="checkbox" :checked="game.me?.settings.autoTransport" @change="autoTransport" /> Leichtverletzte und Krankentransporte künftig ohne Rückfrage ins nächste passende Krankenhaus bringen</label>
      <p v-if="options?.noPad" class="hint">
        {{ options.noPad === 1 ? 'Ein Krankenhaus fehlt hier, weil es' : `${options.noPad} Krankenhäuser fehlen hier, weil sie` }} keinen Hubschrauberlandeplatz {{ options.noPad === 1 ? 'hat' : 'haben' }}. Du baust ihn im Krankenhaus unter „Ausbau“.
        <template v-if="!options.destinations.length">Alarmiere bis dahin einen RTW, er übernimmt den Patienten vor Ort.</template>
      </p>
      <p v-else-if="options && !options.destinations.length && !options.posts.length" class="empty">Du hast dafür noch kein Gebäude.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { padding: 12px; }
.person { margin-bottom: 10px; }
.posts { display: grid; gap: 6px; margin: 0 0 12px; padding: 0; list-style: none; }
.posts li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; padding: 10px; background: var(--surface-2); border-left: 3px solid var(--brand-red); }
.posts span { display: grid; flex: 1 1 220px; }
.auto { display: flex; align-items: center; gap: 8px; padding-top: 12px; color: var(--text-muted); }
.hint { padding: 10px 0 0; color: var(--text-muted); }
</style>
