<script setup lang="ts">
import type { EquipmentType, Picture } from '@/lib/types'
import PackPicture from './PackPicture.vue'

/** Bild aus dem Grafikpack oder eigene Seitenansicht eines Anhängers, Abrollbehälters oder Rollcontainers. */
defineProps<{ kind: EquipmentType['kind']; picture?: Picture; height?: number }>()
</script>

<template>
  <PackPicture v-if="picture" :picture="picture" :height="height" />
  <svg v-else viewBox="0 0 240 110" aria-hidden="true">
    <ellipse cx="120" cy="99" rx="92" ry="5" class="shadow" />
    <template v-if="kind === 'TRAILER'">
      <path class="metal" d="M20 80h44v5H20z" />
      <rect class="body" x="58" y="36" width="140" height="44" rx="4" />
      <path class="stripe" d="M58 62h140v6H58z" />
      <template v-for="x in [118, 148]" :key="x">
        <circle class="tyre" :cx="x" cy="86" r="12" /><circle class="metal" :cx="x" cy="86" r="5" />
      </template>
    </template>
    <template v-else-if="kind === 'CONTAINER'">
      <path class="metal" d="M34 88h170v6H34zM34 44h6v46h-6z" />
      <rect class="body" x="42" y="30" width="160" height="56" rx="3" />
      <path class="line" d="M74 30v56M106 30v56M138 30v56M170 30v56" />
      <path class="stripe" d="M42 66h160v6H42z" />
    </template>
    <template v-else>
      <path class="metal" d="M78 22h5v66h-5zM157 22h5v66h-5zM78 84h84v5H78z" />
      <rect class="body" x="85" y="48" width="70" height="34" rx="2" />
      <path class="line" d="M83 32h74M83 40h74M101 24v24M120 24v24M139 24v24" />
      <circle class="tyre" cx="90" cy="93" r="6" /><circle class="tyre" cx="150" cy="93" r="6" />
    </template>
  </svg>
</template>

<style scoped>
svg { display: block; width: 100%; }
.shadow { fill: rgb(0 0 0 / 35%); }
.body { fill: #b3261e; }
.metal { fill: #9aa3aa; }
.tyre { fill: #111; stroke: #555; stroke-width: 2; }
.stripe { fill: #f2f2f2; }
.line { fill: none; stroke: rgb(0 0 0 / 45%); stroke-width: 2; }
</style>
