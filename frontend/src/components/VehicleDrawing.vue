<script setup lang="ts">
import { computed } from 'vue'
import { uploadedIcon } from '@/lib/icons'
import { pumpOf, waterOf } from '@/lib/shop'
import type { Picture, VehicleType } from '@/lib/types'
import PackPicture from './PackPicture.vue'

/** Eigene Seitenansicht je Fahrzeugart. Der Tank zeigt den Wasservorrat im Verhältnis zu `maxWater`. */
const props = defineProps<{ type: VehicleType; maxWater: number; picture?: Picture; height?: number }>()

const upload = computed(() => uploadedIcon(props.type.icon))
const KNOWN = ['truck', 'ladder', 'command', 'ambulance', 'car', 'bus', 'helicopter', 'boat', 'crane', 'swap']
const shape = computed(() => (KNOWN.includes(props.type.icon) ? props.type.icon : 'truck'))
const heavy = computed(() => ['truck', 'ladder', 'crane', 'swap'].includes(shape.value))
const low = computed(() => shape.value === 'ladder' || shape.value === 'crane')
const wheels = computed(() => ({ truck: [58, 180], ladder: [58, 158, 186], crane: [58, 154, 184], swap: [58, 156, 186], car: [66, 170], boat: [150, 182] })[shape.value] ?? [60, 176])
const fill = computed(() => (waterOf(props.type) && props.maxWater ? Math.max(0.08, waterOf(props.type) / props.maxWater) * 34 : 0))
</script>

<template>
  <PackPicture v-if="picture" :picture="picture" :height="height" />
  <img v-else-if="upload" class="upload" :src="upload" alt="" :style="{ maxHeight: height && `${height}px` }" />
  <svg v-else :class="`org-${type.org}`" :style="{ maxHeight: height && `${height}px` }" viewBox="0 0 240 110" aria-hidden="true">
    <ellipse cx="120" cy="99" rx="104" ry="5" class="shadow" />
    <template v-if="shape === 'helicopter'">
      <path class="body" d="M58 58c0-16 16-26 40-26h22c16 0 26 8 32 18l56 4v8l-60 6c-6 8-14 12-26 12H92c-22 0-34-8-34-22z" />
      <path class="glass" d="M64 56c2-11 14-18 30-18v20z" />
      <path class="line" d="M40 22h140M110 22v10M80 80v10M126 80v10M66 92h76M206 40v28" />
      <path class="stripe" d="M100 60h52v5h-52z" />
    </template>
    <template v-else-if="shape === 'boat'">
      <path class="body" d="M26 52h150l-14 24H50z" />
      <path class="glass" d="M88 34h34l10 18H82z" />
      <path class="stripe" d="M36 60h134l-3 5H40z" />
      <path class="line" d="M40 84h170M162 76l-6 8M60 76l4 8M176 44v8" />
    </template>
    <template v-else-if="shape === 'car'">
      <path class="body" d="M28 72c0-9 5-13 16-15l22-3 18-18c3-3 6-4 11-4h42c6 0 10 2 14 6l16 16 28 4c10 2 13 6 13 14v12H28z" />
      <path class="glass" d="M76 54l14-14c2-2 4-2 6-2h12v16zM114 38h22c4 0 7 1 9 4l11 12h-42z" />
      <path class="stripe" d="M30 68h177v5H30z" />
      <path class="lamp" d="M106 26h18v6h-18z" />
    </template>
    <template v-else>
      <path v-if="heavy" class="body" d="M22 44c0-10 4-16 14-16h38v56H22z" />
      <path v-else class="body" d="M22 60c4-14 14-32 26-32h28v56H22z" />
      <path class="glass" :d="heavy ? 'M27 46c0-8 3-12 10-12h13v18H27zM55 34h14v18H55z' : 'M32 54c4-10 10-20 18-20h6v20zM60 34h12v20H60z'" />
      <rect class="body" x="76" :y="low ? 48 : 24" width="138" :height="low ? 36 : 60" rx="4" />
      <path class="lamp" d="M40 20h18v7H40z" />
      <path class="stripe" d="M22 70h192v5H22z" />
      <template v-if="shape === 'ladder'">
        <path class="line" d="M34 14h170M34 24h170M50 14v10M70 14v10M90 14v10M110 14v10M130 14v10M150 14v10M170 14v10M190 14v10M180 24v24" />
      </template>
      <template v-else-if="shape === 'crane'">
        <path class="body" d="M150 28h40v20h-40z" /><path class="line" d="M184 32L44 8M176 28L44 14M44 8v26M40 34h8M160 20v8M130 15v7M100 10v8M70 8v7" />
      </template>
      <!-- Abrollbehälter auf dem Fahrgestell, vorn der Haken. -->
      <template v-else-if="shape === 'swap'">
        <path class="line" d="M80 66V30h8M90 66h122M112 26v38M134 26v38M156 26v38M178 26v38" /><path class="line" d="M94 24h116v40H94z" />
      </template>
      <template v-else-if="shape === 'ambulance'">
        <path class="glass" d="M90 32h34v18H90z" /><path class="mark" d="M158 32h8v9h9v8h-9v9h-8v-9h-9v-8h9z" />
      </template>
      <path v-else-if="shape === 'bus' || shape === 'command'" class="glass" d="M84 32h26v18H84zM116 32h26v18h-26zM148 32h26v18h-26zM180 32h26v18h-26z" />
      <template v-else-if="fill">
        <!-- Tank im Schnitt: Füllhöhe im Verhältnis zum größten Tank der Auswahl. -->
        <rect class="tank" x="96" y="30" width="72" height="34" rx="3" />
        <path class="water" :d="`M96 ${64 - fill}q9 -4 18 0t18 0t18 0t18 0V64H96z`" />
      </template>
      <path v-else class="line" d="M84 32h36v32H84zM126 32h36v32h-36z" />
      <path v-if="shape === 'command'" class="line" d="M196 24V8M190 12l6-5 6 5" />
      <template v-if="shape === 'truck' && pumpOf(type)">
        <circle class="pump" cx="191" cy="46" r="12" /><path class="pump-mark" d="M191 38v16M183 46h16" />
      </template>
    </template>
    <template v-if="shape !== 'helicopter'">
      <g v-for="x in wheels" :key="x"><circle class="wheel" :cx="x" cy="86" r="13" /><circle class="hub" :cx="x" cy="86" r="5" /></g>
    </template>
  </svg>
</template>

<style scoped>
svg { display: block; width: 100%; height: auto; }
.upload { display: block; max-width: 100%; max-height: 160px; margin: auto; object-fit: contain; }
.shadow { fill: rgb(0 0 0 / 45%); }
.body { fill: var(--org); stroke: #fff; stroke-opacity: 0.35; stroke-width: 1.5; }
.glass { fill: #0d1a24; stroke: #8fb3c9; stroke-width: 1; }
.stripe { fill: #f1f1f1; }
.lamp { fill: #3b8eea; }
.mark { fill: #fff; }
.line { fill: none; stroke: #e4e4e4; stroke-width: 3; stroke-linecap: round; stroke-linejoin: round; }
.tank { fill: rgb(0 0 0 / 55%); stroke: #cfe6f5; stroke-width: 1.5; }
.water { fill: #3b9fe0; }
.pump { fill: #1c1c1c; stroke: #f2c80f; stroke-width: 3; }
.pump-mark { stroke: #f2c80f; stroke-width: 3; stroke-linecap: round; }
.wheel { fill: #0b0b0b; stroke: #777; stroke-width: 2; }
.hub { fill: #9a9a9a; }
</style>
