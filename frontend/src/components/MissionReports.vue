<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock } from '@/lib/format'
import type { Mission } from '@/lib/types'

const TEMPLATES = [
  'Erkundung läuft, weitere Rückmeldung folgt.',
  'Lage unter Kontrolle, eingesetzte Kräfte reichen aus.',
  'Menschen und Tiere sind nicht in Gefahr.',
  'Feuer unter Kontrolle, Nachlöscharbeiten laufen.',
  'Feuer aus.',
  'Straße gesperrt, Umleitung nötig.',
  'Einsatzstelle wird aufgeräumt, Kräfte rücken in Kürze ein.',
]

const props = defineProps<{ mission: Mission }>()
const game = useGame()
const text = ref('')
const toChat = ref(false)
const sending = ref(false)

function insert(event: Event) {
  const select = event.target as HTMLSelectElement
  text.value = [text.value.trim(), select.value].filter(Boolean).join(' ').slice(0, 500)
  select.value = ''
}

async function send() {
  if (!text.value.trim() || sending.value) return
  sending.value = true
  const sent = await game.attempt(() => api.report(props.mission.id, text.value, toChat.value && !!game.alliance).then(() => true))
  sending.value = false
  if (sent) text.value = ''
}
</script>

<template>
  <section>
    <div class="top">
      <h3>Rückmeldung schreiben</h3>
      <label class="muted" :title="game.alliance ? undefined : 'Dafür brauchst du einen Verbund'"><input v-model="toChat" type="checkbox" :disabled="!game.alliance" /> Im Verbundschat posten</label>
    </div>
    <form @submit.prevent="send">
      <select class="input bricks" aria-label="Textbaustein einfügen" title="Textbaustein einfügen" @change="insert">
        <option value="">💬</option>
        <option v-for="line in TEMPLATES" :key="line">{{ line }}</option>
      </select>
      <input v-model="text" class="input" maxlength="500" placeholder="Rückmeldung" aria-label="Rückmeldung" />
      <button class="btn" :disabled="!text.trim() || sending">Absenden</button>
    </form>
    <ul v-if="mission.reports.length" aria-label="Verlauf">
      <li v-for="report in mission.reports" :key="report.id" :class="{ system: !report.author }">
        <time class="muted" :datetime="report.createdAt">{{ formatClock(report.createdAt) }}</time>
        <span><strong>{{ report.author ?? 'Einsatzstelle' }}:</strong> {{ report.text }}</span>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.top { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 12px; margin-bottom: 6px; }
.top label { margin-left: auto; }
h3 { font-size: 15px; }
form { display: flex; gap: 6px; }
.bricks { width: 58px; flex: none; }
ul { max-height: 130px; margin: 6px 0 0; padding: 0; overflow: auto; list-style: none; }
li { display: flex; gap: 8px; padding: 3px 6px; border-bottom: 1px solid var(--line); overflow-wrap: anywhere; }
.system { border-left: 3px solid var(--mission-enroute); }
strong { color: #fff; }
</style>
