<script setup lang="ts">
import { reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { adminApi } from '../../api'
import TargetSearch from '../../components/TargetSearch.vue'
import { useAdmin } from '../../store'
import type { Named } from '../../types'

const emit = defineEmits<{ close: [] }>()
const admin = useAdmin()
const form = reactive({ name: '', tag: '', description: '' })
const leader = ref<Named>()

async function create() {
  if (!leader.value) return
  const leaderId = leader.value.id
  let id: number | undefined
  const done = await admin.run('Verbund angelegt.', async () => {
    id = (await adminApi.createAlliance({ ...form, leaderId })).id
  })
  if (done && id !== undefined) admin.go('verbuende', id)
}
</script>

<template>
  <BaseDialog title="Verbund anlegen" @close="emit('close')">
    <form class="form" @submit.prevent="create">
      <label class="field">Name <input v-model="form.name" class="input" required minlength="3" maxlength="40" /></label>
      <label class="field">Kürzel (2 bis 6 Buchstaben oder Ziffern) <input v-model="form.tag" class="input" required minlength="2" maxlength="6" /></label>
      <label class="field">Beschreibung <textarea v-model="form.description" class="input" maxlength="1000" /></label>
      <TargetSearch v-model="leader" kind="players" label="Leitung" />
      <div class="actions">
        <button class="btn btn-primary" :disabled="!leader">Anlegen</button>
        <button type="button" class="btn" @click="emit('close')">Abbrechen</button>
      </div>
    </form>
  </BaseDialog>
</template>
