<script setup lang="ts">
import { SEVERITY, SEVERITY_TEXT } from '@/lib/persons'
import type { Person } from '@/lib/types'

/** Sichtungskategorie eines Patienten, vor der Sichtung ein Fragezeichen. */
defineProps<{ person: Pick<Person, 'severity'> & { assessed?: boolean } }>()
</script>

<template>
  <span v-if="person.severity" class="tag" :class="`s${person.severity}`" :title="`Sichtung ${SEVERITY[person.severity]}: ${SEVERITY_TEXT[person.severity]}`">{{ SEVERITY[person.severity] }}</span>
  <span v-else-if="person.assessed === false" class="tag" title="Noch hat sich niemand den Patienten angesehen">?</span>
</template>

<style scoped>
.tag { display: inline-block; padding: 0 7px; border-radius: var(--radius); background: var(--hover); color: #fff; font-size: 11px; font-weight: 700; line-height: 18px; }
.s1 { background: #c92a2a; }
.s2 { background: #f2c80f; color: #1b1b1b; }
.s3 { background: #2b8a3e; }
</style>
