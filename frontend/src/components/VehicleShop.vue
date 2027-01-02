<script setup lang="ts">
import { topSpeed } from '@/lib/speed'
import { computed, nextTick, onMounted, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { freeTowVehicle, hasTowVehicle, KIND_NAMES, lockedBy, needsBay, storageOf } from '@/lib/equipment'
import { formatFactor, formatNumber } from '@/lib/format'
import { pictureOf as packPicture } from '@/lib/graphics'
import { isStill } from '@/lib/motion'
import { amountsOf, bestOffer, byCategory, categoryOf, crewOf, isEquipment, nameList, PUMP_EXAMPLES, pumpEffect, pumpOf, searchOffers, SHOP_FILTERS, SHOP_SORTS, shopOffers, waterOf, type Offer, type ShopFilter, type ShopSort } from '@/lib/shop'
import { hornChoice } from '@/lib/siren'
import { requiredText } from '@/lib/staff'
import { useFunds } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import EquipmentDrawing from './EquipmentDrawing.vue'
import VehicleDrawing from './VehicleDrawing.vue'

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const funds = useFunds()
onMounted(() => funds.available && void funds.load())
const busy = ref(false)
const filter = ref<ShopFilter>('all')
const sort = ref<ShopSort>('list')
const category = ref('')
const text = ref('')
const chosen = ref<string>()
const bought = ref('')
const airHorn = ref(false)
/** So viele auf einmal. */
const amount = ref(1)
const many = computed(() => Math.min(20, Math.max(1, Math.floor(amount.value) || 1)))
const detail = useTemplateRef<HTMLElement>('detail')

const building = computed(() => game.buildings.get(props.id))
const own = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.id))
const slots = computed(() => building.value?.slots ?? 0)
const station = computed(() => game.buildingType.get(building.value?.typeId ?? 0))
const used = computed(() => (building.value ? game.takenSlots(building.value) : 0))
const storage = computed(() => (building.value ? storageOf(building.value, station.value) : 0))
const lock = (offer: Offer) => (building.value ? lockedBy(offer.key, building.value, station.value) : [])
const credits = computed(() => game.funds)
/** Zugesagter Zuschuss des Verbunds, er gilt für ein Fahrzeug. */
const grantOf = (offer: Offer) => (isEquipment(offer) ? 0 : funds.granted(offer.key, game.vehiclePrice(offer)))
const available = computed<Offer[]>(() => {
  const key = station.value?.key ?? ''
  return [...game.vehicleTypes, ...game.equipmentTypes].filter((t) => t.active && t.allowedBuildings.includes(key))
})
const rules = computed(() => ({ credits: credits.value, price: (o: Offer) => game.vehiclePrice(o) - grantOf(o), unlocked: (o: Offer) => !lock(o).length }))
/** Filter ohne Unterschied bringen nichts, z. B. „Mit Wassertank“ auf einer Rettungswache. */
const filters = computed(() => SHOP_FILTERS.filter((f) => f.key === 'all' || f.key === 'affordable'
  || ![0, available.value.length].includes(shopOffers(available.value, f.key, 'list', rules.value).length)))
const sorts = computed(() => SHOP_SORTS.filter((s) => (s.key !== 'water' || max.value.water) && (s.key !== 'pump' || max.value.pump)))
const categories = computed(() => byCategory(shopOffers(available.value, 'all', 'list', rules.value)).map((g) => g.name))
const roleLabel = (key: string) => game.vehicleRoles.find((x) => x.key === key)?.label ?? key
const groups = computed(() => byCategory(searchOffers(shopOffers(available.value, filter.value, sort.value, rules.value), text.value, roleLabel)
  .filter((t) => !category.value || categoryOf(t) === category.value)))
const narrowed = computed(() => filter.value !== 'all' || !!category.value)
/** Beim Suchen zeigt das Datenblatt einen Treffer, sonst bleibt die Auswahl stehen. */
const selected = computed(() => {
  const shown = groups.value.flatMap((g) => g.types)
  return (text.value.trim() && shown.length ? shown : available.value).find((t) => t.key === chosen.value) ?? bestOffer(shown, text.value)
})
function reset() {
  filter.value = 'all'
  category.value = ''
}
const max = computed(() => ({
  water: Math.max(0, ...available.value.map(waterOf)),
  pump: Math.max(0, ...available.value.map(pumpOf)),
  crew: Math.max(1, ...available.value.map(crewOf)),
  speed: Math.max(0.1, ...available.value.map((t) => (isEquipment(t) ? 0 : t.speedFactor))),
}))
/** Das Horn lässt sich nur beim THW wählen. */
const choosesHorn = (offer: Offer) => !isEquipment(offer) && hornChoice(offer)
const priceOf = (offer: Offer) => game.vehiclePrice(offer) + (airHorn.value && choosesHorn(offer) ? game.limits.airHornCost : 0)
const total = (offer: Offer) => priceOf(offer) * many.value - grantOf(offer)
const pictureOf = (offer: Offer) => packPicture(game.looks[isEquipment(offer) ? 'equipment' : 'vehicle'](building.value?.userId ?? 0, props.id, offer.key))
const count = (offer: Offer) => (isEquipment(offer) ? building.value?.equipment ?? [] : own.value).filter((o) => o.typeId === offer.id).length
const roleNames = (offer: Offer) => (offer.capabilities.roles ?? []).map(roleLabel).join(', ')
const carriers = (offer: Offer) => (isEquipment(offer) ? nameList(offer.carriers, [...game.vehicleTypes.filter((t) => t.active), ...game.equipmentTypes], 12) : '')

/** An dieses Fahrzeug kommt der Anhänger beim Kauf. */
const towing = (offer: Offer) => (building.value && isEquipment(offer) && offer.kind === 'TRAILER'
  ? freeTowVehicle(offer, own.value, building.value, game.vehicleType, game.equipmentType) : undefined)

function bars(type: Offer) {
  const { water, pump, crew, speed } = max.value
  const kmh = isEquipment(type) ? 0 : topSpeed(type, game.limits)
  return [
    water > 0 && { key: 'water', short: 'Tank', label: 'Wassertank', text: waterOf(type) ? `${formatNumber(waterOf(type))} l` : 'keiner', share: waterOf(type) / water },
    pump > 0 && { key: 'pump', short: 'Pumpe', label: 'Pumpenleistung', text: pumpOf(type) ? `${formatNumber(pumpOf(type))} l/min` : 'keine', share: pumpOf(type) / pump },
    !isEquipment(type) && { key: 'crew', short: 'Sitze', label: 'Besatzung', text: `${type.minCrew} bis ${type.maxCrew}`, share: type.maxCrew / crew },
    isEquipment(type) && type.minCrew > 0 && { key: 'crew', short: 'Bedient ab', label: 'Kräfte im Zugfahrzeug', text: `ab ${type.minCrew}`, share: type.minCrew / crew },
    !isEquipment(type) && { key: 'speed', short: 'Tempo', label: 'Tempo', text: `bis ${formatNumber(kmh)} km/h`, share: type.speedFactor / speed },
  ].filter((b) => !!b)
}

/** Warum der Kauf gerade nicht geht. */
const problem = computed(() => {
  if (!selected.value) return ''
  const offer = selected.value
  const needed = lock(offer)
  if (needed.length) return `Zuerst nötig: ${needed.map((e) => e.name).join(' oder ')}. Bauen kannst du sie unter „Ausbau“.`
  const b = building.value!
  if (isEquipment(offer) && offer.kind === 'MODULE') {
    if (game.freeStorage(b) < offer.size * many.value) return 'Im Lager ist kein Platz mehr. Baue einen Lagerraum.'
  } else if (isEquipment(offer) && needsBay(offer, station.value)) {
    if (!Number.isFinite(game.usedSlots(b, { equipment: offer.key, count: many.value }))) return `Kein Platz frei. Baue einen Stellplatz für ${offer.kind === 'TRAILER' ? 'Anhänger' : 'Abrollbehälter'}.`
  }
  const roomy = isEquipment(offer) && !needsBay(offer, station.value)
  if (roomy && offer.kind === 'TRAILER' && !hasTowVehicle(offer, own.value, game.vehicleType)) return 'Dafür fehlt auf der Wache ein passendes Zugfahrzeug.'
  const slotsNeeded = game.usedSlots(b, isEquipment(offer) ? { equipment: offer.key, count: many.value } : { vehicle: offer.key, count: many.value })
  if (!roomy && slotsNeeded > slots.value && slotsNeeded > game.usedSlots(b)) {
    return 'Alle Stellplätze sind belegt. Baue die nächste Ausbaustufe oder eine Erweiterung mit Stellplätzen.'
  }
  const missing = total(offer) - credits.value
  return missing > 0 ? `Dir fehlen noch ${formatNumber(missing)} Credits.` : ''
})

async function choose(type: Offer) {
  if (chosen.value !== type.key) amount.value = 1
  chosen.value = type.key
  bought.value = ''
  await nextTick()
  // Am Handy steht das Datenblatt über der Liste.
  if (window.matchMedia('(max-width: 900px)').matches) detail.value?.scrollIntoView({ block: 'start', behavior: isStill() ? 'auto' : 'smooth' })
}

async function buy(offer: Offer) {
  busy.value = true
  chosen.value = offer.key
  const number = many.value
  if (isEquipment(offer)) {
    const result = await game.attempt(() => api.buyEquipment(props.id, offer.key, number))
    if (result) {
      game.apply({ type: 'building.updated', at: '', data: result })
      const newest = result.equipment.reduce((a, e) => (e.id > a.id ? e : a))
      const tow = newest.vehicleId ? game.vehicles.get(newest.vehicleId) : undefined
      bought.value = number > 1 ? `${number} × ${offer.shortName} stehen jetzt auf der Wache.` : tow ? `${offer.shortName} hängt jetzt fest an ${tow.callsign} und rückt mit aus.`
        : `${offer.shortName} steht jetzt auf der Wache. ${offer.kind === 'TRAILER' ? 'Ein Zugfahrzeug' : 'Ein Fahrzeug'} gibst du ihm unter „Ausrüstung“.`
    }
  } else {
    const vehicles = await game.attempt(() => api.buyVehicles(props.id, offer.key, airHorn.value && choosesHorn(offer), number))
    if (vehicles) {
      vehicles.forEach((data) => game.apply({ type: 'vehicle.status', at: '', data }))
      bought.value = number > 1 ? `${number} × ${offer.shortName} stehen jetzt auf der Wache.` : `${vehicles[0]!.callsign} steht jetzt auf der Wache.`
    }
  }
  busy.value = false
  amount.value = 1
}
</script>

<template>
  <BaseDialog v-if="building" :title="`Fahrzeug kaufen: ${building.name}`" wide @close="emit('close')">
    <div class="layout">
    <div class="summary">
      <p><span>Guthaben</span><strong>{{ formatNumber(credits) }} Credits</strong></p>
      <p><span>Stellplätze</span><strong>{{ used }} von {{ slots }} belegt</strong></p>
      <p v-if="storage"><span>Lager</span><strong>{{ storage - game.freeStorage(building) }} von {{ storage }} belegt</strong></p>
      <p class="slots" aria-hidden="true"><i v-for="n in Math.min(slots, 20)" :key="n" :class="{ used: n <= used }" /></p>
    </div>
    <div class="tools">
      <input v-model="text" class="input search" type="search" placeholder="Fahrzeug suchen, z. B. LF 20 oder Drehleiter" aria-label="Fahrzeug suchen" />
      <div class="filters" role="group" aria-label="Fahrzeuge filtern">
        <button v-for="f in filters" :key="f.key" class="btn btn-small" :aria-pressed="filter === f.key" @click="filter = f.key">{{ f.label }}</button>
      </div>
      <label v-if="categories.length > 1">Kategorie
        <select v-model="category" class="input"><option value="">Alle</option><option v-for="c in categories" :key="c">{{ c }}</option></select>
      </label>
      <label>Sortieren nach
        <select v-model="sort" class="input"><option v-for="s in sorts" :key="s.key" :value="s.key">{{ s.label }}</option></select>
      </label>
    </div>

      <section v-if="selected" ref="detail" class="detail" data-guide="shop-detail" aria-label="Datenblatt">
        <div class="stage"><EquipmentDrawing v-if="isEquipment(selected)" :kind="selected.kind" :picture="pictureOf(selected)" /><VehicleDrawing v-else :type="selected" :max-water="max.water" :picture="pictureOf(selected)" /></div>
        <h3>{{ selected.shortName }} <span class="muted">{{ selected.name }}</span></h3>
        <dl class="bars">
          <div v-for="bar in bars(selected)" :key="bar.key" :class="bar.key">
            <dt>{{ bar.label }}</dt><dd>{{ bar.text }}</dd>
            <span class="track"><i :style="{ width: `${bar.share * 100}%` }" /></span>
          </div>
        </dl>
        <template v-if="pumpOf(selected)">
          <h4>Abpumpen mit einem {{ selected.shortName }}</h4>
          <ul class="effects">
            <li v-for="example in PUMP_EXAMPLES" :key="example.label">
              <span>{{ example.label }} <small class="muted">z. B. {{ formatNumber(example.amount) }} l/min</small></span>
              <strong>{{ pumpEffect(pumpOf(selected), example.amount, game.limits.pumpMaxFactor) }}</strong>
            </li>
          </ul>
          <p class="muted">Die Leistung aller Fahrzeuge vor Ort zählt zusammen. Mehr als nötig pumpt schneller ab, höchstens {{ formatFactor(game.limits.pumpMaxFactor) }}-mal so schnell.</p>
        </template>
        <p v-if="roleNames(selected)"><span class="muted">Zählt als:</span> {{ roleNames(selected) }}</p>
        <p v-if="(selected.capabilities.persons ?? 1) > 1"><span class="muted">Transport:</span> bis zu {{ selected.capabilities.persons }} Personen gleichzeitig</p>
        <p v-if="amountsOf(selected).length"><span class="muted">Bringt mit:</span> {{ amountsOf(selected).join(', ') }}</p>
        <p v-if="selected.capabilities.waterBonus"><span class="muted">Löschwasser:</span> +{{ selected.capabilities.waterBonus }} % auf das Wasser aller Fahrzeuge vor Ort</p>
        <p v-if="selected.capabilities.treatmentPlaces"><span class="muted">Behandlungsplatz:</span> baut an der Einsatzstelle einen für {{ selected.capabilities.treatmentPlaces }} Patienten auf, der dort wie ein Krankenhaus zählt</p>
        <p v-if="selected.capabilities.load"><span class="muted">Ladefläche:</span> {{ selected.capabilities.load }} Plätze für Rollcontainer</p>
        <template v-if="isEquipment(selected)">
          <p><span class="muted">{{ KIND_NAMES[selected.kind] }} für:</span> {{ carriers(selected) }}</p>
          <p v-if="selected.kind === 'TRAILER'" class="muted">Rückt nicht allein aus, sondern immer mit seinem Zugfahrzeug.<template v-if="towing(selected)"> Kommt an {{ towing(selected)!.callsign }}.</template><template v-else-if="hasTowVehicle(selected, own, game.vehicleType)"> Er teilt sich das Zugfahrzeug mit anderen Anhängern. Welcher mitfährt, wählst du beim Alarmieren.</template></p>
          <p v-if="selected.size"><span class="muted">Braucht:</span> {{ selected.size }} {{ selected.size === 1 ? 'Lagerplatz' : 'Lagerplätze' }}</p>
        </template>
        <p v-if="selected.requiredTrainings.length" class="note">Ausbildung nötig: {{ requiredText(selected, game.trainings) }}</p>
        <p v-if="count(selected)" class="muted">Auf dieser Wache vorhanden: {{ count(selected) }}</p>
        <fieldset v-if="choosesHorn(selected)" class="horn">
          <legend>Horn</legend>
          <label><input v-model="airHorn" type="radio" :value="false" /> E-Horn <span class="muted">kostenlos</span></label>
          <label><input v-model="airHorn" type="radio" :value="true" /> Presslufthorn <span class="muted">+{{ formatNumber(game.limits.airHornCost) }} Credits</span></label>
        </fieldset>
        <div class="buy">
          <label class="amount">Anzahl <input v-model.number="amount" class="input" type="number" min="1" max="20" /></label>
          <strong>{{ formatNumber(total(selected)) }} Credits</strong>
          <button class="btn btn-primary" data-guide="shop-buy" :disabled="busy || !!problem" @click="buy(selected)">{{ many > 1 ? `${many} × ` : '' }}{{ selected.shortName }} kaufen</button>
          <p v-if="grantOf(selected)" class="done">Zuschuss deines Verbunds: {{ formatNumber(grantOf(selected)) }} Credits sind schon abgezogen{{ many > 1 ? ', er gilt für eins der Fahrzeuge' : '' }}.</p>
          <p v-if="problem" class="note">{{ problem }}</p>
          <p class="done" role="status">{{ bought }}</p>
        </div>
      </section>

      <div class="groups" data-guide="shop-cards">
      <section v-for="group in groups" :key="group.name">
      <h3 v-if="categories.length > 1">{{ group.name }} <small>{{ group.types.length }}</small></h3>
      <ul class="cards" :aria-label="categories.length > 1 ? group.name : 'Fahrzeuge'">
        <li v-for="type in group.types" :key="type.key">
          <button class="card" :class="{ expensive: game.vehiclePrice(type) - grantOf(type) > credits || lock(type).length }" :aria-pressed="type.key === selected?.key" @click="choose(type)">
            <span class="picture"><EquipmentDrawing v-if="isEquipment(type)" :kind="type.kind" :picture="pictureOf(type)" /><VehicleDrawing v-else :type="type" :max-water="max.water" :picture="pictureOf(type)" /></span>
            <span class="name"><strong>{{ type.shortName }}</strong><small v-if="count(type)">{{ count(type) }} vorhanden</small></span>
            <span class="mini">
              <span v-for="bar in bars(type).filter((b) => b.key !== 'speed')" :key="bar.key" :class="bar.key" :title="bar.label">
                <span class="short">{{ bar.short }}</span>{{ bar.text }}<span class="track"><i :style="{ width: `${bar.share * 100}%` }" /></span>
              </span>
            </span>
            <span class="price">{{ formatNumber(game.vehiclePrice(type)) }} Credits<small v-if="grantOf(type)">Zuschuss: {{ formatNumber(grantOf(type)) }}</small><small v-if="lock(type).length">braucht {{ lock(type)[0]!.name }}</small></span>
          </button>
        </li>
      </ul>
      </section>
      <p v-if="!groups.length" class="empty" role="status">{{ text.trim() ? `Nichts gefunden zu „${text.trim()}“.` : 'Kein Fahrzeug passt zu dieser Auswahl.' }} <button v-if="narrowed" class="btn btn-small" @click="reset">Filter zurücksetzen</button></p>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.amount input { width: 64px; }
.summary { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 28px; padding: 12px 14px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.summary p { display: grid; }
.summary span { color: var(--text-muted); font-size: 12px; }
.summary .slots { display: flex; flex-wrap: wrap; gap: 4px; }
.slots i { width: 22px; height: 12px; border: 1px solid var(--text-muted); border-radius: 2px; }
.slots .used { background: var(--fms-1); border-color: var(--fms-1); }
.tools { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px 16px; }
.search { flex: 1 0 100%; }
.filters { display: flex; flex-wrap: wrap; gap: 6px; }
.filters [aria-pressed='true'] { background: #fff; border-color: #fff; color: #000; }
.layout { display: grid; grid-template-columns: minmax(0, 1fr) minmax(320px, 420px); grid-template-rows: auto auto 1fr; align-items: start; gap: 14px; padding: 14px; }
.detail { grid-column: 2; grid-row: 1 / span 3; position: sticky; top: 0; display: grid; gap: 10px; padding: 14px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.stage { padding: 14px 18px 6px; border-radius: var(--radius); background: linear-gradient(var(--surface-3) 0 72%, var(--track) 72%); }
.detail h3 { font-size: 20px; }
.detail h3 .muted { display: block; font: 400 13px var(--font-body); }
.detail h4 { margin: 4px 0 0; }
.bars { display: grid; gap: 8px; margin: 0; }
.bars > div { display: grid; grid-template-columns: 1fr auto; gap: 3px 10px; }
.bars dt { color: var(--text-muted); }
.bars dd { margin: 0; font-weight: 600; }
.bars .track { grid-column: 1 / -1; height: 9px; }
.track { display: block; height: 5px; border-radius: var(--radius); background: var(--surface-3); overflow: hidden; }
.track i { display: block; height: 100%; border-radius: inherit; background: #a8a8a8; }
.water .track i { background: #3b9fe0; }
.pump .track i { background: #f2c80f; }
.effects { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
.effects li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 2px 12px; padding: 5px 8px; border-radius: var(--radius); background: var(--surface-3); }
.note { color: var(--fms-3); }
.buy { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 12px; padding-top: 10px; border-top: 1px solid var(--line); }
.buy strong { font-size: 17px; }
.buy p { flex-basis: 100%; }
.horn { display: flex; flex-wrap: wrap; gap: 4px 18px; margin: 0; padding: 0; border: 0; }
.horn legend { padding: 0 0 4px; font-weight: 600; }
.done:empty { display: none; }
.done { color: #69db7c; }
.groups { grid-column: 1; grid-row: 3; display: grid; gap: 20px; }
.groups h3 { margin: 0 0 8px; font-size: 17px; }
.groups small { color: var(--text-muted); font: 400 13px var(--font-body); }
.cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(215px, 1fr)); gap: 10px; margin: 0; padding: 0; list-style: none; }
.card { display: grid; gap: 8px; width: 100%; height: 100%; padding: 10px 12px; text-align: left; background: var(--surface-2); border: 2px solid var(--line); border-radius: var(--radius); }
.card:hover { border-color: var(--text-muted); }
.card[aria-pressed='true'] { border-color: #fff; }
.card.expensive .picture { opacity: 0.45; }
.card.expensive .price { color: var(--text-muted); }
.picture { width: 82%; margin: auto; }
.name { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; }
.name strong { font-size: 15px; }
.name small { color: var(--text-muted); }
.mini { display: grid; grid-template-columns: repeat(auto-fit, minmax(50px, 1fr)); gap: 8px; font-size: 12px; align-self: end; }
.mini .track { margin-top: 3px; }
.price { font-weight: 600; }
.price small { display: block; color: var(--text-muted); font-weight: 400; }
.short { display: block; color: var(--text-muted); font-size: 11px; }
/* Nie höher als das Fenster, sonst läge der Kaufknopf auf Tablets und kleinen Laptops bis zum Ende der Liste unter dem Rand. */
@media (min-width: 901px) {
  .detail { max-height: calc(94vh - 84px); overflow-y: auto; }
  .detail .buy { position: sticky; z-index: 1; bottom: -14px; margin: 0 -14px -14px; padding: 10px 14px 14px; background: var(--surface-2); }
  @supports (height: 100dvh) { .detail { max-height: calc(94dvh - 84px); } }
}
@media (max-width: 900px) {
  .layout { grid-template: none / minmax(0, 1fr); }
  .detail, .groups { grid-column: 1; grid-row: auto; position: static; }
}
</style>
