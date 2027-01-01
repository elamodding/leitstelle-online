<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { adminApi } from '../../../api'
import ConfirmButton from '../../../components/ConfirmButton.vue'
import { useAdmin } from '../../../store'
import type { DiscordRestore } from '../../../types'

/** Holt nach einem Angriff alle auf den neuen Server, die beim Verknüpfen zugestimmt haben. */
const admin = useAdmin()
const state = ref<DiscordRestore>()
const busy = ref(false)
const target = ref('')
const run = computed(() => state.value?.run)
const running = computed(() => !!run.value && !run.value.finishedAt)
const total = computed(() => run.value ? run.value.open + run.value.joined + run.value.present + run.value.revoked + run.value.banned + run.value.full + run.value.failed : 0)
const done = computed(() => run.value ? total.value - run.value.open : 0)
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

async function load() {
  clearTimeout(timer)
  // Im Hintergrund still, die Seite fragt ja gleich wieder nach.
  state.value = await (state.value ? adminApi.discordRestore().catch(() => undefined) : admin.attempt(adminApi.discordRestore)) ?? state.value
  if (!closed) timer = setTimeout(load, running.value ? 2_000 : 15_000)
}
async function act(action: () => Promise<DiscordRestore>, message: string) {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (!next) return
  state.value = next
  admin.notify(message)
  void load()
}
onMounted(load)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})
</script>

<template>
  <div v-if="state" class="boxes">
    <section class="box">
      <h2>Mitglieder zurückholen</h2>
      <p>Wurde dein Discord zerstört oder ziehst du um, holt der Bot alle auf den neuen Server, die das beim Verknüpfen erlaubt haben. Sie müssen nichts tun und bekommen dort von selbst ihre Rollen.</p>
      <dl class="numbers">
        <dt>Lassen sich zurückholen</dt><dd>{{ formatNumber(state.allowed) }}</dd>
        <dt>Verknüpft, aber ohne Erlaubnis</dt><dd>{{ formatNumber(state.linked - state.allowed) }}</dd>
        <dt>Kommen auf den Server</dt><dd>{{ state.server ?? 'keiner gewählt' }}</dd>
      </dl>
      <p v-if="!state.on" class="warning">Das Spiel fragt zurzeit niemanden nach der Erlaubnis. Schalte das unter „System“ → „Discord“ ein.</p>
      <p v-if="state.problem" class="warning">{{ state.problem }}</p>
      <div class="actions">
        <ConfirmButton v-if="running" title="Zurückholen anhalten" text="Wer schon zurück ist, bleibt. Du kannst jederzeit neu beginnen." :disabled="busy" @confirm="act(adminApi.discordRestoreStop, 'Angehalten')">Anhalten</ConfirmButton>
        <ConfirmButton
          v-else title="Mitglieder zurückholen" :text="`${formatNumber(state.allowed)} Mitglieder kommen auf den Server „${state.server}“. Gib zur Sicherheit seinen Namen ein.`" :word="state.server ?? ''"
          :disabled="busy || !!state.problem" @open="target = state.server ?? ''" @confirm="act(() => adminApi.discordRestoreStart(target), 'Der Bot holt die Mitglieder zurück')"
        >Mitglieder zurückholen</ConfirmButton>
      </div>
      <template v-if="run">
        <h3>{{ running ? 'Läuft gerade' : run.stopped ? 'Zuletzt angehalten' : 'Zuletzt' }}</h3>
        <progress :value="done" :max="total || 1" :aria-label="`${done} von ${total}`" />
        <p class="muted">{{ formatNumber(done) }} von {{ formatNumber(total) }}, Server „{{ run.server }}“, begonnen {{ formatDateTime(run.startedAt) }}</p>
        <p v-if="run.stopped" class="muted">Hast du nicht selbst angehalten, hat Discord den Bot mehrmals abgewiesen. Prüfe dann unter „Bot und Aufbau“ das Client-Secret und ob der Bot „Einladung erstellen“ darf. Danach kannst du neu starten, wer schon zurück ist, wird übersprungen.</p>
        <dl class="numbers">
          <dt>Zurückgeholt</dt><dd>{{ formatNumber(run.joined) }}</dd>
          <dt>Waren schon da</dt><dd>{{ formatNumber(run.present) }}</dd>
          <template v-if="run.revoked"><dt>Erlaubnis zurückgezogen</dt><dd>{{ formatNumber(run.revoked) }}</dd></template>
          <template v-if="run.banned"><dt>Auf dem Server gebannt</dt><dd>{{ formatNumber(run.banned) }}</dd></template>
          <template v-if="run.full"><dt>Schon auf zu vielen Servern</dt><dd>{{ formatNumber(run.full) }}</dd></template>
          <template v-if="run.failed"><dt>Aus anderem Grund nicht</dt><dd>{{ formatNumber(run.failed) }}</dd></template>
        </dl>
      </template>
    </section>
    <section class="box">
      <h2>So gehst du vor</h2>
      <ol>
        <li>Lege auf Discord einen neuen Server an. Steht der alte noch, geht es auch dort.</li>
        <li>Lade den Bot mit dem Link unter „Bot und Aufbau“ ein und wähle dort den neuen Server.</li>
        <li>Lass ihn Kanäle und Rollen anlegen.</li>
        <li>Komm hierher zurück und drücke auf „Mitglieder zurückholen“.</li>
      </ol>
      <p class="muted">Hatte jemand Zugriff auf den Bot, setze vorher im Entwicklerportal seinen Token zurück und trage den neuen hier ein. Die Erlaubnisse bleiben gültig. Einen neuen Bot darfst du nicht anlegen, denn sie gelten nur für diesen.</p>
      <h3>Wer den Server verlässt</h3>
      <p class="muted">Geht jemand von sich aus, endet seine Verknüpfung nach zehn Minuten und mit ihr die Erlaubnis. Nach einem Rauswurf oder Bann bleibt sie, und auch, wenn auf einmal viele fehlen. Beides stellst du unter „System“ → „Discord“ ein.</p>
    </section>
  </div>
</template>

<style scoped>
.numbers { display: grid; grid-template-columns: 1fr auto; gap: 6px 16px; margin: 0; }
.numbers dd { margin: 0; text-align: right; font-variant-numeric: tabular-nums; font-weight: 600; }
progress { width: 100%; height: 10px; accent-color: var(--brand-red); }
ol { margin: 0; padding-left: 20px; display: grid; gap: 6px; }
.box p, h3 { margin: 0; }
.warning { color: var(--warning, #f2c80f); }
</style>
