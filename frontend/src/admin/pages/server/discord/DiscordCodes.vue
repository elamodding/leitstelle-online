<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../../api'
import { formatStamp } from '../../../dates'
import { PINGS, splitRole } from '../../../discord'
import { useAdmin } from '../../../store'
import type { DiscordCodes, DiscordOptions } from '../../../types'

/** Jede Woche ein neuer Code auf Discord, der im Spiel Credits bringt. */
const form = defineModel<DiscordOptions>({ required: true })
const props = defineProps<{ ready: boolean; saved: DiscordOptions['life']['weeklyCode'] }>()
const DAYS = ['Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag', 'Sonntag']
const admin = useAdmin()
const state = ref<DiscordCodes>()
const busy = ref(false)
const rules = computed(() => form.value.life.weeklyCode)
const pending = computed(() => JSON.stringify(rules.value) !== JSON.stringify(props.saved))

async function load() {
  state.value = await admin.attempt(adminApi.discordCodes) ?? state.value
}
onMounted(load)
watch(() => `${props.ready}${JSON.stringify(props.saved)}`, load)
async function renew() {
  if (!window.confirm('Jetzt einen neuen Code auf Discord stellen? Der bisherige gilt dann sofort nicht mehr.')) return
  busy.value = true
  const next = await admin.attempt(adminApi.newDiscordCode)
  busy.value = false
  if (!next) return
  state.value = next
  admin.notify('Der neue Code steht auf Discord')
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Wochencode</h2>
      <label class="check"><input v-model="rules.on" type="checkbox" /> Jede Woche ein neuer Code im Kanal „wochencode“</label>
      <p class="muted">Der Bot denkt sich den Code aus und stellt ihn in den Kanal. Spieler geben ihn im Spiel ein und bekommen Credits, jeder einmal. Er gilt, bis der nächste auf Discord steht. Schaltest du ab, gilt keiner mehr.</p>
      <label class="field">Wochentag <select v-model.number="rules.day" class="input"><option v-for="(name, i) in DAYS" :key="name" :value="i + 1">{{ name }}</option></select></label>
      <label class="field">Ab … Uhr <input v-model.number="rules.hour" class="input" type="number" min="0" max="23" required /></label>
      <label class="field">Credits je Spieler <input v-model.number="rules.credits" class="input" type="number" min="1" max="1000000" required /></label>
      <p class="muted">Neue Credits gelten ab dem nächsten Code.</p>
      <label class="field">Benachrichtigen
        <select v-model="rules.ping" class="input">
          <option value="">Niemanden</option>
          <option v-for="key in PINGS" :key="key" :value="key">Rolle {{ splitRole(form.roleNames[key] ?? key).name }}</option>
          <option value="here">@here, alle, die online sind</option>
          <option value="everyone">@everyone, alle</option>
        </select>
      </label>
      <label class="check"><input v-model="rules.linkedOnly" type="checkbox" /> Nur mit verknüpftem Discord-Konto einlösen</label>
      <p class="muted">Mit Haken nimmt das Spiel den Code nur von Spielern an, deren Konto mit Discord verknüpft ist, und jedes Discord-Konto zählt je Code einmal. Ohne Haken kann ihn jeder einlösen, der ihn kennt. Die Nachricht auf Discord passt der Bot an.</p>
      <p v-if="rules.linkedOnly && !form.link.on" class="error" role="status">Das Verknüpfen ist abgeschaltet. Wer noch nicht verknüpft ist, kann deshalb keinen Code einlösen.</p>
    </section>

    <section class="box">
      <h2>Codes</h2>
      <p v-if="state?.hint" class="error" role="status">{{ state.hint }}</p>
      <p v-if="state?.nextAt && saved.on">Der nächste kommt {{ Date.parse(state.nextAt) <= Date.now() ? 'in der nächsten Minute' : `am ${formatStamp(state.nextAt)} Uhr` }}.</p>
      <div v-if="state?.codes.length" class="scroll">
        <table>
          <thead><tr><th>Code</th><th>Auf Discord seit</th><th class="num">Credits</th><th class="num">Eingelöst</th></tr></thead>
          <tbody>
            <tr v-for="(c, i) in state.codes" :key="c.id" :class="{ old: i > 0 || !saved.on }">
              <td><code>{{ c.code }}</code></td><td>{{ c.postedAt ? `${formatStamp(c.postedAt)} Uhr` : 'noch nicht gesendet' }}</td>
              <td class="num">{{ c.postedAt ? formatNumber(c.credits) : '' }}</td><td class="num">{{ formatNumber(c.uses) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="muted">Noch gab es keinen Code. Der erste kommt, sobald der Bot verbunden und der Haken gesetzt ist.</p>
      <div class="actions"><button type="button" class="btn" :disabled="busy || !ready || pending || !saved.on" @click="renew">Jetzt neuen Code</button></div>
      <p class="muted">{{ !ready ? 'Der Bot ist nicht verbunden.' : pending ? 'Speichere zuerst deine Änderungen.' : 'Der geplante folgt dann frühestens drei Tage später, damit jeder Zeit zum Einlösen hat.' }}</p>
    </section>
  </div>
</template>

<style scoped>
.scroll { overflow-x: auto; }
table { width: 100%; border-collapse: collapse; }
th, td { padding: 6px 8px; border-bottom: 1px solid var(--line); text-align: left; white-space: nowrap; }
.num { text-align: right; font-variant-numeric: tabular-nums; }
.old { color: var(--text-muted); }
</style>
