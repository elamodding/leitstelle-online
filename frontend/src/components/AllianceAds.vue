<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { AD_STATE } from '@/lib/alliance'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { AdOffer, AllianceAd } from '@/lib/types'

/** Werbung auf dem Discord-Server, bezahlt aus der Verbundskasse. */
const MIN = 20
const MAX = 1000
const game = useGame()
const { busy, run } = useAllianceAction()
const offer = ref<AdOffer>()
const text = ref('')
const days = ref(1)

const price = computed(() => days.value * (offer.value?.pricePerDay ?? 0))
const running = computed(() => offer.value?.ads.find((a) => a.state === 'RUNNING'))
const past = computed(() => offer.value?.ads.filter((a) => a.state !== 'RUNNING') ?? [])
const problem = computed(() => {
  if (!offer.value?.available) return 'Der Discord-Bot ist gerade nicht erreichbar oder der Kanal für Werbung fehlt.'
  if (text.value.trim().length < MIN) return `Schreib mindestens ${MIN} Zeichen.`
  if (price.value > (game.alliance?.treasury ?? 0)) return 'In der Verbundskasse ist nicht genug Geld.'
  return ''
})

async function load() {
  offer.value = await game.attempt(() => api.allianceAds()) ?? offer.value
}
onMounted(load)

async function book() {
  if (problem.value || !confirm(`Werbung für ${formatNumber(price.value)} Credits aus der Verbundskasse schalten?`)) return
  const done = await run(async () => (offer.value = await api.bookAd(text.value, days.value, price.value)))
  if (!done) return load()
  text.value = ''
  game.toast('Werbung gebucht', 'success')
}
async function stop(ad: AllianceAd) {
  if (!confirm('Werbung beenden? Das Geld gibt es nicht zurück.')) return
  await run(async () => (offer.value = await api.stopAd(ad.id)))
}
</script>

<template>
  <div v-if="offer && game.alliance" class="pane">
    <p>Stell deinen Verbund auf dem Discord-Server vor. Die Verbundskasse zahlt, dann erscheint euer Text {{ offer.perDay }}-mal am Tag im Kanal für Verbundswerbung, höchstens {{ offer.maxDays }} {{ offer.maxDays === 1 ? 'Tag' : 'Tage' }} lang.</p>
    <p>In der Kasse: <strong>{{ formatNumber(game.alliance.treasury) }} Credits</strong></p>

    <div v-if="running" class="card">
      <h3>Läuft gerade</h3>
      <p class="multiline">{{ running.text }}</p>
      <p class="muted"><template v-if="running.sent">{{ running.sent }} von {{ running.total }} Nachrichten gesendet, nächste {{ formatDateTime(running.nextAt) }}.</template><template v-else>{{ running.total }} Nachrichten gebucht, die erste {{ Date.parse(running.nextAt) > Date.parse(running.createdAt) ? `kommt ${formatDateTime(running.nextAt)}` : 'folgt gleich' }}.</template> Gebucht von {{ running.author ?? 'einem gelöschten Konto' }}.</p>
      <p v-if="game.can('FINANCE')"><button class="btn btn-small" :disabled="busy" @click="stop(running)">Werbung beenden</button></p>
    </div>
    <form v-else-if="game.can('FINANCE')" class="card" @submit.prevent="book">
      <h3>Werbung schalten</h3>
      <label class="field">Text <textarea v-model="text" class="input" rows="6" :minlength="MIN" :maxlength="MAX" required placeholder="Wer seid ihr, wo spielt ihr, wen sucht ihr?" /></label>
      <p class="muted">{{ text.trim().length }} von {{ MAX }} Zeichen. Name, Kürzel und Mitgliederzahl ergänzt der Bot. Links und Erwähnungen sind nicht erlaubt.</p>
      <div class="row">
        <label class="row">Laufzeit <select v-model="days" class="input"><option v-for="n in offer.maxDays" :key="n" :value="n">{{ n }} {{ n === 1 ? 'Tag' : 'Tage' }}, {{ n * offer.perDay }} Nachrichten</option></select></label>
        <button class="btn btn-primary" :disabled="busy || !!problem">Für {{ formatNumber(price) }} Credits schalten</button>
      </div>
      <p v-if="problem" class="muted" role="status">{{ problem }}</p>
    </form>
    <p v-else class="muted">Werbung schaltet, wer im Verbund die Kasse verwalten darf.</p>

    <template v-if="past.length">
      <h3>Frühere Werbung</h3>
      <div v-for="ad in past" :key="ad.id" class="card">
        <p class="multiline">{{ ad.text }}</p>
        <p class="muted">{{ formatDateTime(ad.createdAt) }}, {{ AD_STATE[ad.state] }}, {{ ad.sent }} von {{ ad.total }} Nachrichten, {{ formatNumber(ad.price) }} Credits</p>
        <p v-if="!running && game.can('FINANCE')"><button class="btn btn-small" @click="text = ad.text">Text übernehmen</button></p>
      </div>
    </template>
  </div>
</template>
