<script setup lang="ts">
import type { HolidayKey } from '@/lib/types'

/** Figuren der Feiertage, eigene Zeichnungen. Sie hängen klein an der Girlande und tauchen groß zum Anklicken auf. */
defineProps<{ holiday: HolidayKey; size?: number }>()
</script>

<template>
  <svg :width="size ?? 48" :height="size ?? 48" viewBox="0 0 48 48" aria-hidden="true">
    <g v-if="holiday === 'NEW_YEAR'">
      <path d="M24 31v15" stroke="#c9a26b" stroke-width="2.4" stroke-linecap="round" />
      <path d="M24 2c5 4 7 8 7 13H17c0-5 2-9 7-13z" fill="#ffd43b" /><path d="M17 15h14v17H17z" fill="#e3121b" />
      <path d="M17 19l14 5v4l-14-5zM17 27l14 5h-9l-5-2z" fill="#fff" /><path d="M17 25l-6 9h6zM31 25l6 9h-6z" fill="#a50f16" />
      <path d="M20 33h8l-4 9z" fill="#ffa94d" /><path d="M22 33h4l-2 5z" fill="#fff3bf" />
    </g>
    <g v-else-if="holiday === 'CHRISTMAS'">
      <path d="M10 45c0-9 5-15 14-15s14 6 14 15z" fill="#d0141d" /><path d="M21 32h6v13h-6z" fill="#fff" /><path d="M10 41h28v4H10z" fill="#1a1a1a" /><rect x="20.5" y="40.5" width="7" height="5" rx="1" fill="none" stroke="#ffd43b" stroke-width="1.6" />
      <circle cx="24" cy="20" r="9.5" fill="#f3c5a3" />
      <path d="M13 21c0 11 5 17 11 17s11-6 11-17c-3 3-7 4-11 2-4 2-8 1-11-2z" fill="#fff" /><path d="M18 24c2-2 4-2 6 0 2-2 4-2 6 0-2 3-4 3-6 1-2 2-4 2-6-1z" fill="#dee2e6" />
      <circle cx="20.5" cy="18" r="1.3" fill="#222" /><circle cx="27.5" cy="18" r="1.3" fill="#222" /><circle cx="24" cy="21.5" r="2" fill="#e8836b" />
      <path d="M14 14C15 5 24 0 36 6c3 2 4 5 3 9l-4-3-1 2z" fill="#d0141d" /><circle cx="39" cy="16" r="3" fill="#fff" /><rect x="12" y="11.5" width="24" height="5" rx="2.5" fill="#fff" />
    </g>
    <g v-else-if="holiday === 'EPIPHANY'">
      <path d="M29 22L3 40l6-1-4 6 27-17z" fill="#ffe8a3" /><path d="M28 24L10 38M31 27L14 42" stroke="#fff" stroke-width="1.4" stroke-linecap="round" />
      <path d="M32 2l3.600 9.800L46 11.500l-7.200 7.500L43 29l-10-4-9 6 .8-11L16 13.500l10.500-1.700z" fill="#ffd43b" /><path d="M32 2l3.600 9.800L46 11.500 32 18z" fill="#fff3bf" /><path d="M33 25l-9 6 .8-11L32 18z" fill="#e0a800" />
    </g>
    <g v-else-if="holiday === 'NICHOLAS'">
      <path d="M17 6h7v12h-7z" fill="#ffd43b" /><path d="M20 6h1.500v12H20z" fill="#e3121b" /><path d="M27 17c-1-5 0-10 5-10 4 0 4 5 2 5s-1-2 0-2" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" /><path d="M28 14l3 1M29 9l3 1" stroke="#e3121b" stroke-width="2" />
      <path d="M14 20h18v11c4 3 9 3 9 9v4H14z" fill="#c4101a" /><path d="M14 41h27v4H14z" fill="#5c0a0f" /><rect x="11" y="16" width="24" height="7" rx="3.5" fill="#fff" />
    </g>
    <g v-else-if="holiday === 'EMERGENCY_DAY'">
      <rect x="9" y="4" width="30" height="40" rx="4" fill="#e3121b" /><rect x="12" y="7" width="24" height="34" rx="2" fill="none" stroke="#fff" stroke-width="1.5" />
      <path d="M17 13c-2 5 4 14 11 15 2 0 4-1 4-3l-4-3-3 2c-2-1-4-4-4-6l2-2-2-5c-2-1-3 0-4 2z" fill="#fff" /><path d="M16 33l2-1.500V39M23 33l2-1.500V39M29 33.500c0-3 4.500-2.500 4 0L29 39h4.5" fill="none" stroke="#fff" stroke-width="1.7" />
    </g>
    <g v-else-if="holiday === 'VALENTINE'">
      <path d="M24 43C6 30 3 21 5 14 8 5 19 4 24 13 29 4 40 5 43 14c2 7-1 16-19 29z" fill="#e64980" /><path d="M10 18c0-5 3-8 7-8" fill="none" stroke="#ffc2d1" stroke-width="3" stroke-linecap="round" />
    </g>
    <g v-else-if="holiday === 'EASTER'">
      <path d="M24 3c9 0 15 14 15 24 0 11-7 18-15 18S9 38 9 27C9 17 15 3 24 3z" fill="#ffd8a8" /><path d="M11 18q3 4 6.500 0t6.500 0 6.500 0 6.500 0l1.800 7H9.200z" fill="#69b34c" /><path d="M9 29h30l-1 6H10z" fill="#e64980" />
      <g fill="#fff"><circle cx="16" cy="32" r="1.7" /><circle cx="24" cy="32" r="1.7" /><circle cx="32" cy="32" r="1.7" /><circle cx="24" cy="10" r="2" /></g>
    </g>
    <g v-else-if="holiday === 'MAY'">
      <path d="M24 6v39" stroke="#f1f3f5" stroke-width="3.5" /><path d="M24 14v31" stroke="#e3121b" stroke-width="3.5" stroke-dasharray="4 5" /><path d="M24 1l6 9H18zM24 5l8 9H16z" fill="#3f8f3a" />
      <ellipse cx="24" cy="21" rx="14" ry="5" fill="none" stroke="#3f8f3a" stroke-width="4" /><path d="M11 23l-2 12M16 25l-1 13M32 25l1 13M37 23l2 12" stroke-width="2.2" stroke="#ffd43b" /><path d="M16 25l-1 13M37 23l2 12" stroke="#ff6b6b" stroke-width="2.2" />
    </g>
    <g v-else-if="holiday === 'FATHERS_DAY'">
      <path d="M33 25L45 8" stroke="#c9a26b" stroke-width="2.4" stroke-linecap="round" /><path d="M42 6l6 4" stroke="#8a5a2b" stroke-width="3" stroke-linecap="round" />
      <path d="M8 20c0-5 2-7 6-7s6 2 6 7zM21 20V9h4V5h3v4h3v11z" fill="#69a84c" /><path d="M21 13h10v4H21z" fill="#fff3bf" /><path d="M9 20c1-3 3-4 5-4" fill="none" stroke="#b7e08a" stroke-width="1.6" stroke-linecap="round" />
      <path d="M3 20h33l-3 15H6z" fill="#b5702f" /><path d="M4 25h31M5 30h29" stroke="#7a4517" stroke-width="1.6" /><path d="M3 18.500h33v3H3z" fill="#8a5a2b" />
      <circle cx="12" cy="38" r="6.500" fill="#2b2f33" /><circle cx="28" cy="38" r="6.500" fill="#2b2f33" /><circle cx="12" cy="38" r="3" fill="#e3121b" /><circle cx="28" cy="38" r="3" fill="#e3121b" />
    </g>
    <g v-else-if="holiday === 'PENTECOST'">
      <path d="M24 28q1 9-1 18" fill="none" stroke="#3f8f3a" stroke-width="3" stroke-linecap="round" /><path d="M23 41C14 42 9 38 7 32c8-1 14 2 16 9zM25 38c7 1 13-2 15-8-7-1-13 1-15 8z" fill="#4c9a3f" />
      <circle cx="13" cy="19" r="9" fill="#e64980" /><circle cx="35" cy="19" r="9" fill="#e64980" /><circle cx="24" cy="25" r="9" fill="#d6336c" /><circle cx="18" cy="11" r="8.500" fill="#f06595" /><circle cx="30" cy="11" r="8.500" fill="#f06595" />
      <circle cx="24" cy="17" r="9" fill="#f783ac" /><path d="M18 17c1-5 11-5 12 0-1 5-11 5-12 0z" fill="#ffc2d8" /><circle cx="24" cy="17" r="3" fill="#ffe066" />
    </g>
    <g v-else-if="holiday === 'UNITY'">
      <path d="M24 34q-4 5 0 12" fill="none" stroke="#ced4da" stroke-width="1.3" /><clipPath id="balloon"><path d="M24 2c9 0 14 7 14 15 0 9-8 16-14 17-6-1-14-8-14-17C10 9 15 2 24 2z" /></clipPath>
      <g clip-path="url(#balloon)"><path d="M8 0h32v13H8z" fill="#2b2f33" /><path d="M8 13h32v10H8z" fill="#e3121b" /><path d="M8 23h32v14H8z" fill="#ffd43b" /></g><path d="M22 33h4l1.500 3.500h-7z" fill="#ffd43b" /><path d="M16 14c0-4 2-7 5-8" fill="none" stroke="#fff" stroke-opacity=".6" stroke-width="2.5" stroke-linecap="round" />
    </g>
    <g v-else-if="holiday === 'HALLOWEEN'">
      <path d="M23 12c0-4 1-7 5-9l2 3c-3 1-3 3-3 6z" fill="#4c7a2e" /><path d="M24 11c4-3 21-1 21 15 0 12-9 18-14 18-2 0-5-1-7-1s-5 1-7 1C12 44 3 38 3 26 3 10 20 8 24 11z" fill="#e8720c" />
      <path d="M17 12c-6 6-6 25 0 31M31 12c6 6 6 25 0 31M24 11v32" fill="none" stroke="#b9520a" stroke-width="1.6" /><path d="M12 24l5-6 4 6zM27 24l4-6 5 6zM22 29l2-4 2 4zM10 31q14 5 28 0-3 9-14 9T10 31z" fill="#ffe066" /><path d="M17 33v3h3v-2.500zM28 38v-3h3v2z" fill="#e8720c" />
    </g>
    <g v-else-if="holiday === 'MARTIN'">
      <path d="M4 3l24 6" stroke="#8a5a2b" stroke-width="2.600" stroke-linecap="round" /><path d="M27 9v5" stroke="#ced4da" stroke-width="1.400" />
      <circle cx="27" cy="29" r="15" fill="#ffd43b" fill-opacity="0.25" /><ellipse cx="27" cy="29" rx="13" ry="14" fill="#f08c00" /><path d="M27 15c-7 4-7 24 0 28M27 15c7 4 7 24 0 28M14.500 25h25M14.500 33h25" fill="none" stroke="#c25e00" stroke-width="1.500" />
      <path d="M21 13.500h12v3.500H21zM21 41h12v3.500H21z" fill="#7a2b12" /><path d="M27 22c4 4 4 6 4 8a4 4 0 0 1-8 0c0-2 1-4 4-8z" fill="#fff3bf" />
    </g>
    <g v-else-if="holiday === 'CARNIVAL'">
      <path d="M12 24L2 15l1 9-2 9zM36 24l10-9-1 9 2 9z" fill="#f783ac" /><circle cx="24" cy="24" r="13" fill="#e64980" /><path d="M24 11c8 4 8 22 0 26M16 14c6 6 6 14 0 20M32 14c4 6 4 14 0 20" fill="none" stroke="#ffe066" stroke-width="3" />
    </g>
    <g v-else>
      <path d="M12 26L3 19M36 26l9-7M5 21l-3 1M43 21l3 1" stroke="#7a5230" stroke-width="2.2" stroke-linecap="round" /><circle cx="24" cy="34" r="12" fill="#f8f9fa" /><circle cx="24" cy="17" r="8.5" fill="#fff" /><path d="M16 25q8 4 16 0l-1 4q-7 3-14 0z" fill="#e3121b" /><path d="M29 27l3 9-4 1-2-9z" fill="#c4101a" />
      <path d="M15 9h18v2.500H15zM18 1h12v9H18z" fill="#1f2326" /><path d="M18 6h12v3H18z" fill="#e3121b" /><circle cx="21" cy="16" r="1.2" fill="#222" /><circle cx="27" cy="16" r="1.2" fill="#222" /><path d="M24 18l8 2-8 1z" fill="#ff922b" /><circle cx="22" cy="34" r="1.3" fill="#222" /><circle cx="22" cy="40" r="1.3" fill="#222" />
    </g>
  </svg>
</template>
