<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { lockedBy } from '@/lib/equipment'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { Offer } from '@/lib/types'
import { useMarket } from '@/lists'

/** Fahrzeugmarkt: Angebote der Mitglieder, eigene Angebote und verliehene Fahrzeuge. */
const game = useGame()
const market = useMarket()
const busy = ref(false)
onMounted(() => void market.load())
const mine = computed(() => market.data?.offers.filter((o) => o.sellerId === game.me?.id) ?? [])
const loans = computed(() => market.data?.loans ?? [])
const typeName = (id: number) => game.vehicleType.get(id)?.name ?? 'Fahrzeug'
const span = (days: number) => (days === 1 ? 'einen Tag' : `${days} Tage`)
/** Gewählte Wache je Angebot. */
const chosen = reactive<Record<number, number>>({})
const stations = (offer: Offer) => {
  const type = game.vehicleType.get(offer.typeId)
  return [...game.buildings.values()].filter((b) => !b.allianceId && type?.allowedBuildings.includes(game.buildingType.get(b.typeId)?.key ?? '')
    && !lockedBy(type.key, b, game.buildingType.get(b.typeId)).length)
}
async function act(action: Parameters<typeof market.change>[0], text?: string) {
  busy.value = true
  const done = await market.change(action)
  busy.value = false
  if (done && text) game.toast(text, 'success')
}
function accept(offer: Offer) {
  const station = chosen[offer.id] ?? stations(offer)[0]?.id
  if (station === undefined) return
  if (offer.kind === 'SALE' && !confirm(`${offer.callsign} für ${formatNumber(offer.price)} Credits kaufen?`)) return
  void act(() => api.acceptOffer(offer.id, station, offer.price), offer.kind === 'SALE' ? 'Gekauft, das Fahrzeug steht auf deiner Wache' : 'Geliehen, das Fahrzeug steht auf deiner Wache')
}
</script>

<template>
  <div class="pane">
    <section>
      <h3>Angebote der Mitglieder</h3>
      <div v-for="o in market.incoming" :key="o.id" class="card row">
        <div class="what">
          <strong>{{ typeName(o.typeId) }}</strong><span class="muted">{{ o.callsign }}, von {{ o.seller }}{{ o.buyerId ? ', nur für dich' : '' }}{{ o.airHorn ? ', mit Presslufthorn' : '' }}</span>
          <span>{{ o.kind === 'SALE' ? `Kaufen für ${formatNumber(o.price)} Credits` : `Leihen für ${span(o.days)}, kostenlos` }}</span>
          <small class="muted">Angebot bis {{ formatDateTime(o.endsAt) }}</small>
        </div>
        <template v-if="stations(o).length">
          <select class="input" :value="chosen[o.id] ?? stations(o)[0]?.id" :aria-label="`Wache für ${o.callsign}`" @change="chosen[o.id] = Number(($event.target as HTMLSelectElement).value)">
            <option v-for="b in stations(o)" :key="b.id" :value="b.id">{{ b.name }}</option>
          </select>
          <button class="btn btn-primary" :disabled="busy || (o.kind === 'SALE' && game.funds < o.price)" @click="accept(o)">{{ o.kind === 'SALE' ? 'Kaufen' : 'Leihen' }}</button>
        </template>
        <span v-else class="muted">Du hast keine Wache, zu der es passt.</span>
        <button v-if="o.buyerId" class="btn" :disabled="busy" @click="act(() => api.withdrawOffer(o.id))">Ablehnen</button>
      </div>
      <p v-if="!market.incoming.length" class="empty">Gerade bietet niemand etwas an.</p>
    </section>
    <section v-if="mine.length">
      <h3>Deine Angebote</h3>
      <div v-for="o in mine" :key="o.id" class="card row">
        <div class="what"><strong>{{ typeName(o.typeId) }}</strong><span class="muted">{{ o.callsign }}{{ o.buyer ? `, nur für ${o.buyer}` : '' }}</span>
          <span>{{ o.kind === 'SALE' ? `${formatNumber(o.price)} Credits` : `zum Leihen für ${span(o.days)}` }}</span></div>
        <button class="btn" :disabled="busy" @click="act(() => api.withdrawOffer(o.id))">Zurückziehen</button>
      </div>
    </section>
    <section v-if="loans.length">
      <h3>Verliehen und geliehen</h3>
      <div v-for="l in loans" :key="l.vehicleId" class="card row">
        <div class="what"><strong>{{ typeName(l.typeId) }}</strong><span class="muted">{{ l.callsign }}</span>
          <span>{{ l.ownerId === game.me?.id ? `verliehen an ${l.borrower}` : `geliehen von ${l.owner}` }}, {{ l.recalled ? 'kommt zurück, sobald es auf der Wache steht' : `bis ${formatDateTime(l.endsAt)}` }}</span></div>
        <button v-if="!l.recalled" class="btn" :disabled="busy" @click="act(() => api.endLoan(l.vehicleId))">{{ l.ownerId === game.me?.id ? 'Zurückholen' : 'Zurückgeben' }}</button>
      </div>
    </section>
    <p class="muted">Anbieten kannst du ein Fahrzeug in seinem Fenster unter „Im Verbund weitergeben“. Besatzung und Ausrüstung bleiben beim Besitzer. Damit niemand über Zweitkonten Geld verschiebt, gibt es eine Preisspanne, eine Grenze je Woche und eine Wartezeit für neue Mitglieder.</p>
  </div>
</template>

<style scoped>
section { display: grid; gap: 8px; }
.what { display: grid; flex: 1 1 240px; gap: 2px; }
</style>
