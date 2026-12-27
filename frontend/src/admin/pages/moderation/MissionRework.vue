<script setup lang="ts">
import { ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import type { OwnMissionEntry } from '@/lib/types'
import MissionForm from '../../components/MissionForm.vue'
import type { MissionContent } from '../../types'

/** Das Team bessert den Einsatz eines Spielers nach, auch die Vergütung. */
const props = defineProps<{ mission: OwnMissionEntry; button: string; busy: boolean }>()
const emit = defineEmits<{ save: [data: MissionContent]; close: [] }>()
const before = JSON.stringify(props.mission.data)
const data = ref(JSON.parse(before) as MissionContent)
const leave = () => JSON.stringify(data.value) === before || confirm('Änderungen verwerfen?')
</script>

<template>
  <BaseDialog :title="`„${mission.data.keyword}“ von ${mission.author}`" wide :may-close="leave" @close="emit('close')">
    <form id="mission-rework" class="form" @submit.prevent="emit('save', data)">
      <MissionForm v-model="data" community />
    </form>
    <template #footer><button class="btn btn-primary" form="mission-rework" :disabled="busy">{{ button }}</button></template>
  </BaseDialog>
</template>

<style scoped>
.form { padding: 14px; }
</style>
