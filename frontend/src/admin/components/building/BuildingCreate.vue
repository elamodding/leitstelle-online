<script setup lang="ts">
import { computed, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import type { Building } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { Position } from '../../types'
import AdminMap from '../AdminMap.vue'

const props = defineProps<{ userId?: number; allianceId?: number; buildings: Building[] }>()
const emit = defineEmits<{ created: [id: number]; close: [] }>()
const admin = useAdmin()
const type = ref('')
const name = ref('')
const point = ref<Position>()
const busy = ref(false)
const types = computed(() => {
  const owner = props.allianceId === undefined ? 'PLAYER' : 'ALLIANCE'
  return (admin.choices?.buildingTypes ?? []).filter((t) => t.active && (t.capacity.owner === 'BOTH' || t.capacity.owner === owner))
})
const valid = computed(() => type.value !== '' && name.value.trim() !== '' && point.value !== undefined)

async function submit() {
  if (!valid.value || !point.value) return
  const position = point.value
  busy.value = true
  let id: number | undefined
  const done = await admin.run('Gebäude angelegt', async () => {
    id = (await adminApi.addBuilding({ userId: props.userId, allianceId: props.allianceId, type: type.value, name: name.value.trim(), ...position })).id
  })
  busy.value = false
  if (done && id !== undefined) emit('created', id)
}
</script>

<template>
  <BaseDialog title="Gebäude anlegen" @close="emit('close')">
    <form class="form" @submit.prevent="submit">
      <div class="fields">
        <label class="field">Typ
          <select v-model="type" class="input" required>
            <option value="" disabled>Bitte wählen</option>
            <option v-for="t in types" :key="t.key" :value="t.key">{{ t.name }}</option>
          </select>
        </label>
        <label class="field">Name <input v-model="name" class="input" maxlength="60" required /></label>
      </div>
      <AdminMap v-model="point" :marks="buildings" />
      <div class="actions"><button class="btn btn-primary" :disabled="busy || !valid">Anlegen</button></div>
    </form>
  </BaseDialog>
</template>
