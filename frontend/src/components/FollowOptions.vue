<script setup lang="ts">
import type { FollowOffer } from '@/lib/courses'
import { formatNumber } from '@/lib/format'

/** Folgelehrgänge als Einträge einer Auswahl. */
defineProps<{ groups: { label: string; offers: FollowOffer[] }[] }>()
</script>

<template>
  <optgroup v-for="g in groups" :key="g.label" :label="g.label">
    <option v-for="o in g.offers" :key="o.training.key" :value="o.training.key">{{ o.training.name }} ({{ o.price ? `${formatNumber(o.price)} Credits je Person` : 'kostenlos' }})</option>
  </optgroup>
</template>
