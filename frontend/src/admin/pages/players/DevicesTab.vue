<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import DeviceList from '@/components/DeviceList.vue'
import type { TeamDeviceState } from '@/lib/device'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import EmptyNote from '../../components/EmptyNote.vue'
import { useAdmin } from '../../store'

/** Technische Daten der Geräte dieses Spielers. Es gibt sie nur mit seiner Erlaubnis, sonst steht hier, woran es liegt. */
const props = defineProps<{ id: number; revision: number }>()
const admin = useAdmin()
const state = ref<TeamDeviceState>()
const busy = ref(false)
const load = async () => { state.value = (await admin.attempt(() => adminApi.playerDevices(props.id))) ?? state.value }
onMounted(load)
watch(() => props.revision, load)

/** Wer schon ganz zugestimmt hat, muss nicht noch einmal gefragt werden. */
const askable = computed(() => state.value?.available && !(state.value.allowed && state.value.personal))
async function ask() {
  busy.value = true
  const result = await admin.attempt(() => adminApi.askForDevices(props.id))
  busy.value = false
  if (result) state.value = result
  else await load()
}
</script>

<template>
  <p v-if="!state" class="muted">Wird geladen …</p>
  <section v-else-if="state.devices.length" class="box">
    <h2>Technische Daten <span class="muted">mit Erlaubnis des Spielers</span></h2>
    <DeviceList :devices="state.devices" />
    <p class="muted">Browser runden den Arbeitsspeicher, Firefox und Safari nennen ihn gar nicht. Den Namen des Prozessors verrät kein Browser.</p>
  </section>
  <EmptyNote v-else-if="state.allowed === false" icon="fullscreen" title="Der Spieler hat abgelehnt">{{ state.answeredAt ? `Seine Antwort vom ${formatDateTime(state.answeredAt)} Uhr. ` : '' }}Technische Daten seiner Geräte werden nicht gespeichert.</EmptyNote>
  <EmptyNote v-else-if="!state.available" icon="fullscreen" title="Technische Daten werden gerade nicht erhoben">Gefragt wird nur mit veröffentlichter Datenschutzerklärung und solange der Schalter in den Spieleinstellungen unter „Funktionen“ an ist.</EmptyNote>
  <EmptyNote v-else-if="state.allowed && !state.personal" icon="fullscreen" title="Neue Erlaubnis steht noch aus">Der Spieler hat zugestimmt, als das Team nur Zahlen über alle zusammen sehen konnte. Das Spiel fragt ihn noch einmal.</EmptyNote>
  <EmptyNote v-else-if="state.allowed" icon="fullscreen" title="Noch kein Gerät gemeldet">Der Spieler hat zugestimmt. Die Daten kommen, wenn er das nächste Mal spielt.</EmptyNote>
  <EmptyNote v-else icon="fullscreen" title="Der Spieler hat noch nicht geantwortet">Das Spiel fragt ihn beim Spielen, nach 14 Tagen ohne Antwort noch einmal.</EmptyNote>
  <section v-if="askable" class="box again">
    <h2>Noch einmal fragen</h2>
    <p v-if="state!.requestedAt">Die Frage ist seit {{ formatDateTime(state!.requestedAt) }} Uhr unterwegs. Der Spieler hat sie noch nicht gesehen.</p>
    <template v-else>
      <p v-if="state!.askedAt">Zuletzt gesehen am {{ formatDateTime(state!.askedAt) }} Uhr, seitdem ohne neue Antwort.</p>
      <p class="muted">Spielt er gerade, erscheint die Frage sofort oder sobald kein anderes Fenster offen ist. Sonst sieht er sie beim nächsten Besuch. Er darf wieder ablehnen, bis dahin gilt seine bisherige Antwort.</p>
      <ConfirmButton v-if="admin.can('PLAYERS_ACCOUNT')" title="Frage senden" :text="state!.allowed === false ? 'Der Spieler hat schon einmal abgelehnt. Trotzdem noch einmal fragen, ob das Spiel technische Daten seiner Geräte speichern darf?' : 'Den Spieler noch einmal fragen, ob das Spiel technische Daten seiner Geräte speichern darf?'" :disabled="busy" @confirm="ask">Frage erneut senden</ConfirmButton>
      <p v-else class="muted">Zum Senden fehlt dir ein Recht, dasselbe wie für Nachrichten an Spieler.</p>
    </template>
  </section>
</template>

<style scoped>
.again { margin-top: 14px; }
.again p { margin: 0 0 10px; }
.again .btn { justify-self: start; }
</style>
