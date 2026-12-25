<script setup lang="ts">
import { orgIcon } from '@/lib/icons'
import type { MissionOrg } from '@/lib/types'

defineProps<{ org: MissionOrg; size?: number }>()
</script>

<template>
  <!-- eslint-disable-next-line vue/no-v-html -- feste, eigene SVG-Pfade -->
  <span class="icon" :class="`org-${org}`" v-html="orgIcon(org, size)" />
</template>

<style scoped>
.icon { display: inline-grid; place-items: center; padding: 3px; border-radius: var(--radius); background: var(--org); color: #fff; flex: none; }
</style>
