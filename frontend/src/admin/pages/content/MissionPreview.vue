<script setup lang="ts">
import { computed } from 'vue'
import { describeMission } from '../../missionText'
import { useAdmin } from '../../store'
import type { MissionContent } from '../../types'

const props = defineProps<{ mission: MissionContent }>()
const admin = useAdmin()
const lines = computed(() => describeMission(props.mission, admin.missionChoices))
</script>

<template>
  <div class="box">
    <h2>Vorschau</h2>
    <dl class="facts">
      <template v-for="(line, i) in lines" :key="i">
        <dt>{{ line.label }}</dt>
        <dd>{{ line.text }}</dd>
      </template>
    </dl>
  </div>
</template>
