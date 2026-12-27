<script setup lang="ts">
import { computed } from 'vue'
import { useMissionChoices } from '@/lib/missionChoices'
import { describeMission, describeOrigin } from '../../missionText'
import type { MissionContent } from '../../types'

/** Alle Angaben eines Einsatzes zum Durchlesen. */
const props = defineProps<{ mission: MissionContent }>()
const choices = useMissionChoices()
const lines = computed(() => [...describeMission(props.mission, choices.value), ...describeOrigin(props.mission, choices.value)])
</script>

<template>
  <dl class="facts"><template v-for="(line, i) in lines" :key="i"><dt>{{ line.label }}</dt><dd>{{ line.text }}</dd></template></dl>
</template>
