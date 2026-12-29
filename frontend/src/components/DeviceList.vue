<script setup lang="ts">
import { KIND_NAMES, type DeviceReport, type StoredDevice } from '@/lib/device'
import { formatDateTime } from '@/lib/format'
import { nameOf } from '@/lib/quality'

/** Technische Daten je Gerät, in den Einstellungen des Spielers und auf seiner Seite im Admin-Bereich. */
defineProps<{ devices: StoredDevice[] }>()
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
  <div>
    <article v-for="entry in devices" :key="entry.id">
      <h4>{{ KIND_NAMES[entry.device.kind] }} mit {{ entry.device.system }}, {{ entry.device.browser }} <small class="muted">zuletzt {{ formatDateTime(entry.seenAt) }}</small></h4>
      <dl><template v-for="[name, value] in facts(entry.id, entry.device)" :key="name"><dt>{{ name }}</dt><dd>{{ value }}</dd></template></dl>
    </article>
  </div>
</template>

<style scoped>
article { padding: 10px 0; border-top: 1px solid var(--line); }
h4 { margin: 0 0 6px; }
h4 small { font-weight: 400; }
dl { display: grid; grid-template-columns: max-content minmax(0, 1fr); gap: 3px 16px; margin: 0; }
dt { color: var(--text-muted); }
dd { margin: 0; overflow-wrap: anywhere; }
</style>
