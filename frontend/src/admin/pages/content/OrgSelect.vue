<script setup lang="ts">
import type { Org } from '@/lib/types'
import { ORG_LABEL, ORGS } from '../../content'

/** Bei vorhandenen Typen gesperrt, der Server lehnt einen Wechsel ab. */
defineProps<{ locked: boolean }>()
const model = defineModel<Org>({ required: true })
</script>

<template>
  <label class="field">Organisation
    <select v-model="model" class="input" :disabled="locked">
      <option v-for="org in ORGS" :key="org" :value="org">{{ ORG_LABEL[org] }}</option>
    </select>
  </label>
</template>
