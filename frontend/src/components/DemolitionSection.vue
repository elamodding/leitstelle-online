<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import type { Building, Demolition } from '@/lib/types'

/** Abriss: Kosten und Erstattung nennt der Server, abgerissen wird erst nach einer Rückfrage. */
const props = defineProps<{ building: Building; vehicles: number }>()
const emit = defineEmits<{ demolished: [] }>()
const game = useGame()
const offer = ref<Demolition>()
const asking = ref(false)
const busy = ref(false)
const freeSeconds = computed(() => (new Date(offer.value?.freeUntil ?? 0).getTime() - game.now) / 1000)
const funds = computed(() => (props.building.allianceId ? game.alliance?.treasury : game.me?.credits) ?? 0)

async function load() {
  offer.value = (await game.attempt(() => api.demolition(props.building))) ?? undefined
}
onMounted(load)

async function ask() {
  await load()
  asking.value = !!offer.value
}

async function demolish() {
  const fee = offer.value?.fee
  if (fee === undefined) return
  busy.value = true
  const { id } = props.building
  const done = await game.attempt(async () => {
    await api.demolish(props.building, fee)
    return true
  })
  busy.value = false
  asking.value = false
  if (done) {
    game.removeBuilding(id)
    emit('demolished')
  } else await load()
}
</script>

<template>
  <section class="demolition">
    <h3>Gebäude abreißen</h3>
    <template v-if="offer">
      <p v-if="!offer.fee && freeSeconds > 0">Noch {{ formatDuration(freeSeconds) }} kostenlos. Du bekommst alles zurück, was du für das Gebäude und dort gekaufte Fahrzeuge bezahlt hast: <strong>{{ formatNumber(offer.refund) }} Credits<template v-if="offer.premium"> und {{ formatNumber(offer.premium) }} Premium</template></strong>.</p>
      <p v-else>Die Frist für die volle Erstattung ist vorbei. Der Abriss kostet <strong>{{ formatNumber(offer.fee) }} Credits</strong>. Je weiter ein Gebäude ausgebaut ist, desto teurer wird er.</p>
      <div v-if="asking" class="ask" role="alert">
        <p><strong>„{{ building.name }}“ wirklich abreißen?</strong>
          <template v-if="vehicles || building.personnel"> Auch {{ vehicles }} {{ vehicles === 1 ? 'Fahrzeug' : 'Fahrzeuge' }} und {{ building.personnel }} Personen sind dann weg.</template>
          Das lässt sich nicht rückgängig machen.</p>
        <button class="btn btn-primary" :disabled="busy" @click="demolish">Ja, abreißen</button>
        <button class="btn" :disabled="busy" @click="asking = false">Behalten</button>
      </div>
      <button v-else class="btn" :disabled="funds < offer.fee" @click="ask">Abreißen …</button>
    </template>
  </section>
</template>

<style scoped>
.demolition { display: grid; justify-items: start; gap: 8px; }
h3 { font-size: 15px; }
.ask { display: flex; flex-wrap: wrap; gap: 8px; padding: 12px; border: 1px solid var(--brand-red); border-radius: 6px; }
.ask p { flex-basis: 100%; }
</style>
