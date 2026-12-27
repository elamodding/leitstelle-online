<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { PriceRange, Vehicle } from '@/lib/types'
import { useMarket } from '@/lists'

/** Ein Fahrzeug Mitgliedern des Verbunds zum Kauf oder zum Leihen anbieten. */
const props = defineProps<{ vehicle: Vehicle }>()
const game = useGame()
const market = useMarket()
const loan = computed(() => market.loanOf(props.vehicle.id))
const offer = computed(() => market.data?.offers.find((o) => o.vehicleId === props.vehicle.id))
const others = computed(() => game.alliance?.members.filter((m) => m.id !== game.me?.id).sort((a, b) => a.name.localeCompare(b.name)) ?? [])

const range = ref<PriceRange>()
const kind = ref<'SALE' | 'LOAN'>('LOAN')
const price = ref(0)
const days = ref(3)
const buyer = ref(0)
const busy = ref(false)
const valid = computed(() => (kind.value === 'LOAN' ? days.value >= 1 && days.value <= game.limits.loanDays
  : !!range.value && !range.value.reason && price.value >= range.value.min && price.value <= range.value.max))

async function open() {
  busy.value = true
  range.value = await game.attempt(() => api.priceRange(props.vehicle.id)) ?? undefined
  busy.value = false
  if (range.value) price.value = range.value.max
}
async function send() {
  busy.value = true
  const done = await market.change(() => api.offerVehicle({ vehicleId: props.vehicle.id, kind: kind.value, buyerId: buyer.value || null, price: kind.value === 'SALE' ? price.value : 0, days: kind.value === 'LOAN' ? days.value : 0 }))
  busy.value = false
  if (!done) return
  range.value = undefined
  game.toast('Dein Angebot steht im Fahrzeugmarkt des Verbunds', 'success')
}
async function act(action: Parameters<typeof market.change>[0]) {
  busy.value = true
  await market.change(action)
  busy.value = false
}
</script>

<template>
  <h3>Im Verbund weitergeben</h3>
  <div v-if="loan" class="bar">
    <span>{{ loan.recalled ? 'Geht zurück, sobald es auf der Wache steht. Es gehört' : `Geliehen bis ${formatDateTime(loan.endsAt)} von` }} <strong>{{ loan.owner }}</strong>.</span>
    <button v-if="!loan.recalled" class="btn" :disabled="busy" @click="act(() => api.endLoan(vehicle.id))">Zurückgeben</button>
  </div>
  <div v-else-if="offer" class="bar">
    <span>{{ offer.kind === 'SALE' ? `Für ${formatNumber(offer.price)} Credits angeboten` : `Zum Leihen angeboten, ${offer.days === 1 ? 'einen Tag' : `${offer.days} Tage`}` }}{{ offer.buyer ? `, nur für ${offer.buyer}` : '' }}, bis {{ formatDateTime(offer.endsAt) }}.</span>
    <button class="btn" :disabled="busy" @click="act(() => api.withdrawOffer(offer!.id))">Angebot zurückziehen</button>
  </div>
  <form v-else-if="range" class="form" @submit.prevent="send">
    <div class="kinds" role="radiogroup" aria-label="Art des Angebots">
      <label><input v-model="kind" type="radio" value="LOAN" /> Verleihen</label>
      <label><input v-model="kind" type="radio" value="SALE" :disabled="!!range.reason" /> Verkaufen</label>
    </div>
    <label v-if="kind === 'LOAN'">Tage <input v-model.number="days" class="input" type="number" min="1" :max="game.limits.loanDays" required /></label>
    <label v-else>Preis <input v-model.number="price" class="input" type="number" :min="range.min" :max="range.max" required /></label>
    <label>Für <select v-model="buyer" class="input"><option :value="0">Alle im Verbund</option><option v-for="m in others" :key="m.id" :value="m.id">{{ m.name }}</option></select></label>
    <button class="btn btn-primary" :disabled="busy || !valid">Anbieten</button>
    <button type="button" class="btn" @click="range = undefined">Abbrechen</button>
    <p class="muted">{{ range.reason ?? (kind === 'SALE' ? `Zwischen ${formatNumber(range.min)} und ${formatNumber(range.max)} Credits.` : 'Verleihen kostet nichts. Danach kommt das Fahrzeug von selbst zurück, sein Stellplatz bleibt frei.') }} Besatzung und Ausrüstung bleiben bei dir.</p>
  </form>
  <div v-else class="bar">
    <button class="btn" :disabled="busy" @click="open">Anbieten …</button>
    <span class="muted">Verkaufe oder verleihe dieses Fahrzeug an Mitglieder deines Verbunds.</span>
  </div>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
.bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 0 10px 10px; }
.form { display: flex; flex-wrap: wrap; align-items: end; gap: 10px; padding: 0 10px 10px; }
.form > label { display: grid; gap: 4px; font-weight: 600; }
.form > p { flex-basis: 100%; }
.kinds { display: flex; gap: 14px; min-height: 38px; align-items: center; }
.kinds label { display: flex; align-items: center; gap: 6px; }
.input { font-weight: 400; }
</style>
