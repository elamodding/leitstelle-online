<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { allowDevice, deviceData, KIND_NAMES, loadDevices, type DeviceReport } from '@/lib/device'
import { formatDateTime } from '@/lib/format'
import { nameOf } from '@/lib/quality'
import SettingSwitch from './SettingSwitch.vue'

/** Erlaubnis für technische Daten und alles, was gerade gespeichert ist. */
const game = useGame()
const busy = ref(false)
const redraw = ref(0)
const state = computed(() => deviceData.state)
onMounted(() => loadDevices(game.me!.id).catch(() => undefined))

async function change(allowed: boolean) {
  busy.value = true
  const done = await game.attempt(async () => { await allowDevice(game.me!.id, allowed); return true })
  busy.value = false
  redraw.value++
  if (done && !allowed) game.toast('Die technischen Daten sind gelöscht', 'success')
}
const number = (value: number) => value.toLocaleString('de-DE')
const facts = (id: string, d: DeviceReport): [string, string][] => ([
  ['Grafikkarte', d.gpu ?? 'verrät der Browser nicht'],
  ['Prozessorkerne', d.cores ? number(d.cores) : 'verrät der Browser nicht'],
  ['Arbeitsspeicher', d.memoryGb ? `etwa ${number(d.memoryGb)} GB oder mehr` : 'verrät der Browser nicht'],
  ['Bildschirm', `${d.width} × ${d.height}, Faktor ${number(d.ratio)}`],
  ['Grafik', nameOf(d.quality)],
  ['Bilder je Sekunde', d.fps === undefined || d.fps === null ? 'noch nicht gemessen' : number(d.fps)],
  ['Zufällige Nummer', id],
])
</script>

<template>
  <section v-if="state && (state.available || state.allowed)" class="devices">
    <h3>Technische Daten</h3>
    <SettingSwitch
      :key="redraw" :on="!!state.allowed" :disabled="busy" label="Technische Daten meiner Geräte speichern"
      hint="Grafikkarte, Prozessorkerne, Arbeitsspeicher und Ähnliches. Damit machen wir das Spiel auf Geräten wie deinem schneller. Freiwillig, gilt für alle deine Geräte. Schaltest du es aus, löschen wir alles sofort. Bist du jünger als 16, frag vorher deine Eltern." @change="change"
    />
    <details v-if="state.devices.length">
      <summary>{{ state.devices.length === 1 ? 'Ein Gerät gespeichert' : `${state.devices.length} Geräte gespeichert` }}</summary>
      <article v-for="entry in state.devices" :key="entry.id">
        <h4>{{ KIND_NAMES[entry.device.kind] }} mit {{ entry.device.system }}, {{ entry.device.browser }} <small class="muted">zuletzt {{ formatDateTime(entry.seenAt) }}</small></h4>
        <dl><template v-for="[name, value] in facts(entry.id, entry.device)" :key="name"><dt>{{ name }}</dt><dd>{{ value }}</dd></template></dl>
      </article>
    </details>
  </section>
</template>

<style scoped>
.devices { display: grid; gap: 4px; border-top: 1px solid var(--line); margin: 0 16px; padding: 14px 0 16px; }
h3 { margin: 0; }
summary { padding: 6px 0; cursor: pointer; }
article { padding: 10px 0; border-top: 1px solid var(--line); }
h4 { margin: 0 0 6px; }
h4 small { font-weight: 400; }
dl { display: grid; grid-template-columns: max-content minmax(0, 1fr); gap: 3px 16px; margin: 0; }
dt { color: var(--text-muted); }
dd { margin: 0; overflow-wrap: anywhere; }
</style>
