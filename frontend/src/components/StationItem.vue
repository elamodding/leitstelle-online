<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { isUnfinished, remaining } from '@/lib/construction'
import { fittedType } from '@/lib/drone'
import { formatDuration, formatNumber } from '@/lib/format'
import { imageUrl } from '@/lib/graphics'
import { useNear } from '@/lib/near'
import { notReadyReason } from '@/lib/staff'
import type { Building, StationSummary, Vehicle } from '@/lib/types'
import { kindOf } from '@/lib/volunteers'
import FmsBadge from './FmsBadge.vue'
import MusterLine from './MusterLine.vue'
import OrgIcon from './OrgIcon.vue'

/** Eine Wache in der Wachenliste. Als eigener Baustein zeichnet eine Meldung nur die betroffene Wache neu statt aller. */
const props = defineProps<{ building: Building; vehicles: Vehicle[]; collapsed: boolean; numbers?: StationSummary; days: number }>()
defineEmits<{ toggle: [] }>()
const game = useGame()
const guide = useGuide()

/** Die Fahrzeuge weit unten in der Liste entstehen erst, wenn man in ihre Nähe rollt. Bis dahin hält die Liste ihnen den Platz frei. */
const near = useNear(useTemplateRef<HTMLElement>('item'))
const ROW = 29
const org = computed(() => game.buildingType.get(props.building.typeId)?.org ?? 'fire')
/** Eigenes Zeichen der Wache oder das aus dem Grafikpack, wie auf der Karte. */
const symbol = computed(() => game.looks.icon(props.building.userId, props.building.id, game.buildingType.get(props.building.typeId)?.key))
const kindName = computed(() => kindOf(props.building, game.buildingType.get(props.building.typeId))?.name)
const taken = computed(() => game.takenSlots(props.building))
const limit = computed(() => game.stationLimit(props.building.id))
const minBreathing = computed(() => (props.building.volunteer ? game.limits.minBreathing : 0))
</script>

<template>
  <section ref="item">
    <div class="station">
      <button class="link name" :aria-expanded="!collapsed" @click="$emit('toggle')">
        <svg v-if="building.slots" class="arrow" viewBox="0 0 10 10" width="9" height="9" aria-hidden="true"><path d="M3 1l4 4-4 4" fill="none" stroke="currentColor" stroke-width="1.8" /></svg>
        <img v-if="symbol" class="symbol" :src="imageUrl(symbol)" alt="" />
        <OrgIcon v-else :org="org" :size="14" />
        <span class="words">{{ building.name }} <span class="muted">
          <template v-if="building.allianceId">Verbund · </template>
          <template v-if="kindName">{{ kindName }} · </template>
          <template v-else-if="building.volunteer">{{ org === 'fire' ? 'FF' : 'Ehrenamt' }} · </template>
          <template v-if="building.constructions.length"><span class="work">{{ isUnfinished(building) ? 'im Bau' : 'Ausbau' }}, noch {{ formatDuration(remaining(building.constructions[0]!, game.now)) }}</span> </template>
          <template v-if="building.slots">{{ taken }}/{{ building.slots }}</template>
          <template v-if="building.personnelCapacity"> · Personal {{ building.personnel }}/{{ building.personnelCapacity }}</template>
          <template v-if="building.control"><template v-if="building.slots"> · </template>{{ building.control.kind }} · Disponenten {{ building.control.dispatchers.length }}/{{ game.limits.dispatchers + building.control.gear.desks }}</template>
          <template v-if="building.classrooms">Lehrgänge {{ building.courses.length }}/{{ building.classrooms }}</template>
          <template v-if="building.beds"><template v-if="building.slots"> · </template>Betten {{ building.occupied }}/{{ building.beds }}</template>
          <template v-if="building.cells"> · Zellen {{ building.occupied }}/{{ building.cells }}</template>
        </span></span>
      </button>
      <button class="btn btn-small btn-quiet" :data-guide="building.id === guide.station?.id ? 'station-details' : undefined" @click="game.dialog = { kind: 'building', id: building.id }">Details</button>
    </div>
    <button v-if="numbers" class="numbers" :aria-label="`${building.name}: Statistik öffnen`" @click="game.dialog = { kind: 'building', id: building.id, tab: 'statistics' }">
      <span><b>{{ formatNumber(numbers.credits) }}</b> Credits</span>
      <span><b>{{ formatNumber(numbers.driven) }}</b> gefahren</span>
      <span><b>{{ formatNumber(numbers.generated) }}</b> entstanden</span>
      <span><b>{{ numbers.open }}/{{ limit }}</b> offen</span>
      <small>{{ days }} Tage</small>
    </button>
    <MusterLine :building="building" />
    <div v-if="building.slots" class="fold" :class="{ closed: collapsed }" :inert="collapsed"><ul v-if="near">
      <li v-for="vehicle in vehicles" :key="vehicle.id">
        <FmsBadge :status="game.statusOf(vehicle)" />
        <button class="link" title="Auf der Karte zeigen" @click="game.locate(vehicle)">{{ vehicle.callsign }}</button>
        <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}<template v-if="vehicle.reserve || vehicle.standsInFor"> · {{ vehicle.standsInFor ? 'springt ein' : 'Reserve' }}</template></span>
        <button class="btn btn-small btn-quiet more" :aria-label="`${vehicle.callsign}: Details`" @click="game.dialog = { kind: 'vehicle', id: vehicle.id }">Details</button>
        <small v-if="vehicle.status === 6" class="reason">{{ notReadyReason(vehicle, fittedType(game.vehicleType.get(vehicle.typeId), vehicle), game.trainings, minBreathing) }}</small>
        <small v-else-if="vehicle.stagingId" class="reason calm"><template v-if="game.stagingAreas.get(vehicle.stagingId)?.coversId">{{ game.stagingAreas.get(vehicle.stagingId)?.name }}</template><template v-else>{{ vehicle.status === 2 ? 'Steht im' : 'Gehört zum' }} Raum „{{ game.stagingAreas.get(vehicle.stagingId)?.name }}“</template></small>
      </li>
      <li v-if="!vehicles.length" class="muted">Noch keine Fahrzeuge. Kaufe das erste unter „Details“.</li>
    </ul><div v-else :style="{ height: `${Math.max(1, vehicles.length) * ROW + 12}px` }" /></div>
  </section>
</template>

<style scoped>
/* Was gerade nicht zu sehen ist, muss der Browser auch nicht berechnen. */
section { content-visibility: auto; contain-intrinsic-size: auto 80px; }
.numbers { display: flex; flex-wrap: wrap; gap: 2px 14px; width: 100%; padding: 5px 10px 5px 27px; background: none; border: 0; border-bottom: 1px solid var(--line); color: var(--text-muted); font-size: 13px; text-align: left; cursor: pointer; }
.numbers:hover { background: var(--surface-2); }
.numbers b { color: #fff; }
.numbers small { margin-left: auto; }
.station { display: flex; align-items: center; gap: 8px; padding: 5px 8px 5px 10px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.name { flex: 1; display: flex; align-items: center; gap: 8px; color: #fff; font-weight: 600; }
.symbol { flex: none; width: 24px; height: 24px; object-fit: contain; }
.words { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.name .muted { display: block; font-size: 13px; font-weight: 400; }
.arrow { flex: none; color: var(--text-muted); transition: rotate var(--calm) var(--ease); }
[aria-expanded='true'] .arrow { rotate: 90deg; }
.fold { display: grid; grid-template-rows: 1fr; transition: grid-template-rows var(--calm) var(--ease); }
.fold.closed { grid-template-rows: 0fr; }
.fold > ul { min-height: 0; overflow: hidden; }
.fold.closed > ul { padding-block: 0; }
ul { margin: 0; padding: 4px 8px 8px 16px; list-style: none; transition: padding var(--calm) var(--ease); }
.name:hover { text-decoration: none; }
.work { color: #e0a526; }
.more { margin-left: auto; }
.reason { flex-basis: 100%; padding-left: 28px; color: var(--fms-3); }
li .calm { color: var(--text-muted); }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 3px 0; }
li > .link { flex: 1 1 110px; min-width: 0; text-align: left; overflow-wrap: anywhere; }
</style>
