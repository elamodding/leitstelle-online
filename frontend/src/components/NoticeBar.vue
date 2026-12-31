<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { formatClock, formatDateTime, formatDuration } from '@/lib/format'
import { adviceOn, lagTest, startLagTest } from '@/lib/lagTest'
import { viewedPlayer } from '@/lib/api'
import { pageZoom, tooSmall } from '@/lib/pageZoom'
import { advice, dismissAdvice, lowered, nameOf, setQuality, takeAdvice, watchSpeed } from '@/lib/quality'
import UiIcon from './UiIcon.vue'

/** Ankündigungen des Teams und der Countdown bis zur Wartung. */
const HOUR = 3600
const game = useGame()
const remaining = computed(() => {
  const at = game.world.maintenanceAt
  return at ? (new Date(at).getTime() - game.now) / 1000 : undefined
})
/** Geplantes Update, sobald es nahe genug ist. */
const planned = computed(() => {
  const at = game.world.plannedUpdateAt
  const left = at ? (new Date(at).getTime() - game.now) / 1000 : 0
  return at && !game.updating && left > 0 && left <= game.limits.updateNoticeMinutes * 60 && seenUpdate.value !== at ? { at, left } : undefined
})
/** Ein weggeklickter Hinweis kommt für dasselbe Update nicht wieder. */
const seenUpdate = ref(localStorage.getItem('updateSeen'))
function hideUpdate(at = game.world.updateAt) {
  seenUpdate.value = at ?? null
  localStorage.setItem('updateSeen', seenUpdate.value ?? '')
}

// Mit Strg und Mausrad ist der Browser-Zoom schnell verstellt, und er merkt ihn sich für diese Seite.
const zoom = ref(1)
const accepted = ref(Number(localStorage.getItem('smallView')) || 0)
const measure = () => { zoom.value = pageZoom(window.outerWidth, window.innerWidth) }
function keepSmall() {
  accepted.value = zoom.value
  localStorage.setItem('smallView', String(zoom.value))
}
onMounted(() => { measure(); window.addEventListener('resize', measure) })
onBeforeUnmount(() => window.removeEventListener('resize', measure))
onBeforeUnmount(watchSpeed())

// Nach dem Abmelden hängt die Messung an keinem Ticket eines anderen Kontos.
onBeforeUnmount(() => Object.assign(lagTest, { shown: false, report: undefined, draft: undefined, reply: undefined }))
function reportLag() {
  lagTest.shown = false
  lagTest.writing = true
  game.dialog = { kind: 'help', tab: 'tickets' }
}
</script>

<template>
  <!-- Der Hinweis selbst muss trotz Verkleinerung lesbar sein. -->
  <p v-if="tooSmall(zoom, accepted)" class="bar" role="status" :style="{ fontSize: `${1 / zoom}em` }">
    <strong>Dein Browser zeigt die Seite stark verkleinert</strong>
    <span class="text">Drücke Strg und 0, am Mac Cmd und 0, dann passt die Größe wieder.</span>
    <button class="btn" :style="{ fontSize: 'inherit' }" @click="keepSmall">So lassen</button>
  </p>
  <p v-if="advice" class="bar" role="status">
    <span class="text"><strong>Das Spiel läuft auf diesem Gerät nicht flüssig.</strong> Empfohlen ist die Grafik „{{ nameOf(advice) }}“. Ändern kannst du sie jederzeit unter „Einstellungen“.</span>
    <button class="btn btn-small" @click="takeAdvice">Umstellen</button>
    <button class="btn btn-small" @click="dismissAdvice">So lassen</button>
  </p>
  <p v-if="lowered" class="bar" role="status">
    <span class="text"><strong>Damit das Spiel flüssiger läuft, zeigt es jetzt die Grafik „{{ nameOf(lowered) }}“.</strong> Am Spiel selbst ändert sich nichts. Du findest die Auswahl unter „Einstellungen“.</span>
    <button class="btn btn-small" @click="setQuality('high')">Lieber volle Grafik</button>
    <button class="btn btn-small" aria-label="Hinweis schließen" @click="lowered = undefined"><UiIcon name="close" /></button>
  </p>
  <!-- Der Countdown ändert sich jede Sekunde, Vorleseprogramme nennen ihn deshalb nicht. -->
  <p v-if="lagTest.left" class="bar" role="status">
    <span class="text"><strong>Das Spiel misst gerade.</strong> Mach einfach weiter, am besten das, was sonst ruckelt.</span>
    <span class="countdown" aria-hidden="true">noch {{ lagTest.left }} s</span>
  </p>
  <p v-else-if="lagTest.shown" class="bar" role="status">
    <span v-if="lagTest.report" class="text"><strong>{{ lagTest.report.fps }} Bilder je Sekunde, {{ lagTest.report.jerks }} Aussetzer.</strong> {{ adviceOn(lagTest.report) }} Du kannst sie eine Stunde lang mit jedem Ticket und jeder Antwort mitschicken.</span>
    <span v-else class="text">Die Messung hat nicht geklappt. Lass das Spiel dabei im Vordergrund.</span>
    <button v-if="lagTest.report && game.has('tickets') && !viewedPlayer" class="btn btn-small" @click="reportLag">An das Team schicken</button>
    <button class="btn btn-small" @click="startLagTest">Noch einmal messen</button>
    <button class="btn btn-small" aria-label="Hinweis schließen" @click="lagTest.shown = false"><UiIcon name="close" /></button>
  </p>
  <p v-if="game.updating && !game.connected" class="bar" role="status">
    <strong>Das Update läuft gerade</strong>
    <span>Es geht gleich von selbst weiter, dein Spielstand bleibt erhalten.</span>
  </p>
  <p v-else-if="game.updating && seenUpdate !== game.world.updateAt" class="bar" role="status">
    <span class="text">Gleich kommt ein kurzes Update.</span>
    <button class="btn btn-small" aria-label="Hinweis schließen" @click="hideUpdate()"><UiIcon name="close" /></button>
  </p>
  <p v-if="planned" class="bar" role="status">
    <span class="text">Um {{ formatClock(planned.at) }} Uhr kommt ein kurzes Update. Dein Spielstand bleibt erhalten.<template v-if="game.limits.updateFinishes"> Offene Einsätze enden dann, bezahlt wird nur, was schon abgearbeitet ist. Großlagen und globale Lagen laufen weiter.</template></span>
    <span class="countdown" aria-hidden="true">noch {{ formatDuration(planned.left) }}</span>
    <button class="btn btn-small" aria-label="Hinweis schließen" @click="hideUpdate(planned.at)"><UiIcon name="close" /></button>
  </p>
  <!-- Der Countdown ändert sich jede Sekunde, Vorleseprogramme nennen deshalb nur den Beginn. -->
  <p v-if="remaining !== undefined && game.world.maintenanceAt" class="bar warning" role="status">
    <strong>Wartung ab {{ formatDateTime(game.world.maintenanceAt) }} Uhr</strong>
    <span v-if="remaining < HOUR" class="countdown" aria-hidden="true">{{ remaining > 0 ? `noch ${formatDuration(remaining)}` : 'beginnt jetzt' }}</span>
    <span>Dein Spielstand bleibt erhalten.</span>
  </p>
  <p v-for="banner in game.banners" :key="banner.id" class="bar" :class="{ warning: banner.level === 'WARNING' }" role="status">
    <span class="text">{{ banner.text }}</span>
    <button class="btn btn-small" aria-label="Ankündigung schließen" @click="game.hideBanner(banner.id)"><UiIcon name="close" /></button>
  </p>
</template>

<style scoped>
.bar { display: flex; flex-wrap: wrap; justify-content: center; align-items: center; gap: 4px 12px; padding: 5px 12px; background: var(--surface-3); border-bottom: 1px solid var(--line); color: #fff; }
.warning { background: #5c3a00; border-color: #f59f00; }
.text { min-width: 0; overflow-wrap: anywhere; }
.countdown { font-variant-numeric: tabular-nums; }
</style>
