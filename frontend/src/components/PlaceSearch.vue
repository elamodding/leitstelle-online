<script setup lang="ts">
import { ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { Place } from '@/lib/types'

const game = useGame()
const query = ref('')
const places = ref<Place[]>([])
const active = ref(0)
const open = ref(false)
const searched = ref('')
let timer: ReturnType<typeof setTimeout> | undefined

watch(query, (text) => {
  clearTimeout(timer)
  if (text.trim().length < 2) {
    places.value = []
    searched.value = ''
    return
  }
  timer = setTimeout(async () => {
    const result = await api.places(text, game.mapCenter).catch(() => [])
    if (query.value !== text) return
    places.value = result
    searched.value = text
    active.value = 0
  }, 200)
})

function select(place?: Place) {
  if (!place) return
  if (place.kind === 'address') game.focusOn(place.lat, place.lon, 18, place.name)
  else if (place.kind === 'street') game.focusOn(place.lat, place.lon, 16, place.name)
  else game.focusOn(place.lat, place.lon, 13)
  open.value = false
}

function move(step: number) {
  if (places.value.length) active.value = (active.value + step + places.value.length) % places.value.length
}
</script>

<template>
  <div class="search" @focusout="open = false">
    <input
      v-model="query" class="input" type="search" placeholder="Ort oder Adresse suchen" aria-label="Ort oder Adresse suchen" role="combobox"
      aria-controls="place-list" :aria-expanded="open && places.length > 0"
      :aria-activedescendant="open && places.length ? `place-${active}` : undefined"
      @focus="open = true" @input="open = true" @keydown.enter.prevent="select(places[active])"
      @keydown.down.prevent="move(1)" @keydown.up.prevent="move(-1)" @keydown.esc="open = false"
    />
    <ul v-if="open && searched" id="place-list" role="listbox">
      <li
        v-for="(place, i) in places" :id="`place-${i}`" :key="i" role="option" :aria-selected="i === active"
        @mousedown.prevent="select(place)" @mousemove="active = i"
      >
        {{ place.name }} <span class="muted">{{ [place.postcode, place.city].filter(Boolean).join(' ') }}</span>
      </li>
      <li v-if="!places.length" class="muted">Nichts gefunden. Versuche es mit „Straße Hausnummer, Ort“.</li>
    </ul>
  </div>
</template>

<style scoped>
.search { position: relative; width: min(280px, 40vw); }
.input { padding: 5px 9px; }
ul { position: absolute; z-index: 2000; top: 100%; left: 0; right: 0; margin: 4px 0 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); }
li { padding: 6px 8px; border-radius: var(--radius); cursor: pointer; }
li[aria-selected='true'] { background: var(--hover); color: #fff; }
</style>
