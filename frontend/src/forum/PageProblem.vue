<script setup lang="ts">
import PageProblem from '@/site/PageProblem.vue'
import { signIn } from './forum'

defineProps<{ problem: { status: number; text: string } }>()
defineEmits<{ retry: [] }>()
</script>

<template>
  <PageProblem :problem="problem" @retry="$emit('retry')"><button v-if="problem.status === 401" class="btn btn-primary" @click="signIn">Mit Spielkonto anmelden</button></PageProblem>
</template>
