<script setup lang="ts">
import type { BoardTheme } from '@/lib/types'

/** Gezeichneter Lageplan hinter den Abschnitten. Nur Hintergrund, die Abschnitte liegen darüber. */
defineProps<{ theme: BoardTheme }>()
const people = (n: number, x: number, y: number, w: number, h: number) =>
  Array.from({ length: n }, (_, i) => [x + ((i * 61) % 100) / 100 * w, y + ((i * 37) % 97) / 97 * h] as const)
</script>

<template>
  <svg viewBox="0 0 1000 620" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
    <rect width="1000" height="620" class="ground" />
    <template v-if="theme === 'MARCH'">
      <path class="block" d="M0 0h300v90H0zM380 0h220v110H380zM690 0h310v60H690zM0 330h230v290H0zM440 330h170v290H440zM440 230h170v50H440zM960 230h40v390h-40z" />
      <path class="road wide" d="M-20 200Q250 130 480 170T1020 130" /><path class="mark" d="M-20 200Q250 130 480 170T1020 130" />
      <path class="road" d="M335-20v660M650-20v660M-20 300h370M650 330h380" /><circle class="road ring" cx="335" cy="470" r="66" /><circle class="green" cx="335" cy="470" r="38" />
      <path class="green" d="M700 380h230v210H700z" /><circle v-for="([x, y], i) in people(70, 200, 150, 560, 40)" :key="i" class="person" :cx="x" :cy="y" r="4" /><circle v-for="([x, y], i) in people(40, 720, 400, 190, 170)" :key="`p${i}`" class="person" :cx="x" :cy="y" r="4" />
    </template>
    <template v-else-if="theme === 'VENUE'">
      <path class="green" d="M250 60h500v500H250z" /><path class="block" d="M400 60h200v70H400z" /><path class="line" d="M400 130l-40 40h280l-40-40M430 60l20-30h100l20 30" />
      <path class="road" d="M-20 310h270M125-20v660M750 310h270" /><path class="line" d="M250 60h500v500H250z" stroke-dasharray="14 9" />
      <path class="slots" d="M30 390h70v190H30zM150 390h70v190h-70zM30 437h70M30 484h70M30 531h70M150 437h70M150 484h70M150 531h70" />
      <path class="block" d="M800 90h60v44h-60zM880 90h60v44h-60zM800 160h60v44h-60zM820 420h120v120H820z" /><circle v-for="([x, y], i) in people(110, 300, 200, 400, 320)" :key="i" class="person" :cx="x" :cy="y" r="4" />
    </template>
    <template v-else-if="theme === 'FIRE'">
      <path class="road" d="M-20 90h1040M-20 540h1040M250-20v660M750-20v660" /><path class="mark" d="M-20 90h1040M-20 540h1040M250-20v660M750-20v660" />
      <path class="block" d="M20 140h180v130H20zM20 320h180v170H20zM800 140h180v130H800zM800 320h180v170H800z" /><path class="block hurt" d="M330 190h340v250H330z" />
      <path class="line" d="M330 315h340M500 190v250" /><path class="smoke" d="M420 260q-60-70 20-110-20-60 60-80 90-10 80 60 70 40 10 110-60 60-170 20z" />
      <path class="flame" d="M450 350q-40-60 20-110 0 40 26 50 6-50-6-80 70 40 60 110-6 50-50 54-40 0-50-24z" /><circle class="water" cx="210" cy="180" r="9" /><path class="hose" d="M210 180q60 30 60 90t70 60" />
    </template>
    <template v-else-if="theme === 'MEDICAL'">
      <path class="road wide" d="M-20 560h1040M640-20v600" /><path class="mark" d="M-20 560h1040M640-20v600" /><path class="green" d="M30 30h540v450H30zM710 30h260v450H710z" />
      <path class="tent" d="M390 200h90v80h-90zM500 200h90v80h-90zM390 300h90v80h-90zM500 300h90v80h-90z" /><path class="line" d="M390 200l90 80M480 200l-90 80M500 200l90 80M590 200l-90 80M390 300l90 80M480 300l-90 80M500 300l90 80M590 300l-90 80" />
      <path class="slots" d="M740 60h200v180H740zM790 60v180M840 60v180M890 60v180" /><path class="block" d="M740 330h200v110H740z" /><circle v-for="([x, y], i) in people(24, 90, 90, 220, 110)" :key="i" class="person" :cx="x" :cy="y" r="5" />
    </template>
    <template v-else-if="theme === 'TECHNICAL'">
      <path class="road wide" d="M-20 380h1040" /><path class="mark" d="M-20 380h1040" /><path class="block" d="M80 60h200v180H80zM720 60h200v180H720zM60 450h230v130H60zM700 450h230v130H700z" />
      <path class="block hurt" d="M360 320l20-190 60 30 40-90 50 80 60-40 40 210z" /><path class="line" d="M380 300l60-120M470 300l20-180M560 300l-10-130M320 320l60-90M680 320l-50-90" />
      <path class="rubble" d="M340 330l30-20 22 24-24 18zM420 338l26-22 30 16-14 22zM520 334l34-18 20 26-30 14zM610 330l24-20 28 20-20 20z" />
    </template>
    <template v-else-if="theme === 'WATER'">
      <path class="green" d="M0 0h1000v620H0z" /><path class="lake" d="M330-20q-60 160 0 300t-80 360h520q-60-180 10-340T700-20z" /><path class="wave" d="M400 150q20-14 40 0t40 0 40 0M480 250q20-14 40 0t40 0 40 0M400 380q20-14 40 0t40 0 40 0M520 470q20-14 40 0t40 0 40 0" />
      <path class="road" d="M150-20q-60 300 0 660M880-20q50 320-20 660" /><path class="block" d="M262 470h120v18H262zM340 440h16v80h-16zM820 450h100v80H820z" />
    </template>
    <template v-else>
      <path class="green" d="M0 0h1000v620H0z" /><path class="slope" d="M0 0h620L430 200 520 420 300 620H0z" /><path class="contour" d="M-10 90Q300 40 640-20M-10 190Q340 130 760-20M-10 300Q400 220 890-20M-10 410Q460 310 1010 10M-10 520Q520 400 1010 130M60 640Q600 480 1010 250M330 640Q720 540 1010 380" />
      <path class="trees" d="M110 330l24-54 24 54zM170 370l24-54 24 54zM90 420l24-54 24 54zM220 320l24-54 24 54zM240 410l24-54 24 54zM150 470l24-54 24 54z" /><path class="block" d="M340 520h110v60H340z" /><circle class="pad" cx="830" cy="450" r="70" /><path class="line" d="M806 420v60M854 420v60M806 450h48M395 520L560 20" />
    </template>
  </svg>
</template>

<style scoped>
svg { display: block; width: 100%; height: 100%; }
.ground { fill: #242425; }
.block { fill: #3a3a3d; stroke: #4c4c50; }
.hurt { fill: #4a3433; stroke: #7c4a47; }
.road { fill: none; stroke: #4a4a4e; stroke-width: 34; }
.wide { stroke-width: 58; }
.ring { stroke-width: 30; }
.mark { fill: none; stroke: #8b8a86; stroke-width: 2; stroke-dasharray: 16 14; }
.green, .slope { fill: #2c342b; }
.slope { fill: #343a33; }
.line { fill: none; stroke: #77757a; stroke-width: 3; }
.slots { fill: none; stroke: #66656a; stroke-width: 2; }
.person { fill: #b7b2a8; opacity: 0.55; }
.smoke { fill: #15151580; }
.flame { fill: #c4541c; opacity: 0.85; }
.water { fill: #c8ced3; }
.hose { fill: none; stroke: #c9c3b8; stroke-width: 5; }
.tent { fill: #d8d4cb; opacity: 0.35; }
.rubble { fill: #6a5a55; }
.lake { fill: #29383d; }
.wave { fill: none; stroke: #54686e; stroke-width: 3; }
.contour { fill: none; stroke: #4d564b; stroke-width: 2; }
.trees { fill: #3f4e3b; }
.pad { fill: none; stroke: #77757a; stroke-width: 4; }
</style>
