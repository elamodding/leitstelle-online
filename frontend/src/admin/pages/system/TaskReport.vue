<script setup lang="ts">
import { computed } from 'vue'
import { taskReport } from '../../server'
import type { SystemOverview } from '../../types'

const props = defineProps<{ tasks: SystemOverview['tasks'] }>()
const report = computed(() => taskReport(props.tasks))
</script>

<template>
  <p v-if="report" role="status" :class="{ failed: !tasks.waiting && tasks.status?.state === 'FAILED' }">{{ report }}</p>
</template>

<style scoped>
.failed { color: #ff8787; }
p { overflow-wrap: anywhere; }
</style>
