<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import DeviceList from '@/components/DeviceList.vue'
import type { DeviceState } from '@/lib/device'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import { useAdmin } from '../../store'

/** Technische Daten der Geräte dieses Spielers. Es gibt sie nur mit seiner Erlaubnis, sonst steht hier, woran es liegt. */
const props = defineProps<{ id: number; revision: number }>()
const admin = useAdmin()
const state = ref<DeviceState>()
const load = async () => { state.value = (await admin.attempt(() => adminApi.playerDevices(props.id))) ?? state.value }
onMounted(load)
watch(() => props.revision, load)
</script>

<template>
  <p v-if="!state" class="muted">Wird geladen …</p>
  <section v-else-if="state.devices.length" class="box">
    <h2>Technische Daten <span class="muted">mit Erlaubnis des Spielers</span></h2>
    <DeviceList :devices="state.devices" />
    <p class="muted">Browser runden den Arbeitsspeicher, Firefox und Safari nennen ihn gar nicht. Den Namen des Prozessors verrät kein Browser.</p>
  </section>
  <EmptyNote v-else-if="state.allowed === false" icon="fullscreen" title="Der Spieler hat abgelehnt">Technische Daten seiner Geräte werden nicht gespeichert.</EmptyNote>
  <EmptyNote v-else-if="!state.available" icon="fullscreen" title="Technische Daten werden gerade nicht erhoben">Gefragt wird nur mit veröffentlichter Datenschutzerklärung und solange der Schalter in den Spieleinstellungen unter „Funktionen“ an ist.</EmptyNote>
  <EmptyNote v-else-if="state.allowed && !state.personal" icon="fullscreen" title="Neue Erlaubnis steht noch aus">Der Spieler hat zugestimmt, als das Team nur Zahlen über alle zusammen sehen konnte. Das Spiel fragt ihn noch einmal.</EmptyNote>
  <EmptyNote v-else-if="state.allowed" icon="fullscreen" title="Noch kein Gerät gemeldet">Der Spieler hat zugestimmt. Die Daten kommen, wenn er das nächste Mal spielt.</EmptyNote>
  <EmptyNote v-else icon="fullscreen" title="Der Spieler hat noch nicht geantwortet">Das Spiel fragt ihn beim Spielen, nach 14 Tagen ohne Antwort noch einmal.</EmptyNote>
</template>
