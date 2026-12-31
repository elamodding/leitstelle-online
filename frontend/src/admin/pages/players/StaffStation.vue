<script setup lang="ts">
import { computed, ref } from 'vue'
import { trainingName } from '@/lib/staff'
import type { Building, Member } from '@/lib/types'
import { adminApi } from '../../api'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'

/** Personal einer Wache samt Einstellen. */
const props = defineProps<{ building: Building; members: Member[]; editable: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const selected = defineModel<number[]>('selected', { required: true })
const admin = useAdmin()
const count = ref(1)
const trainings = ref<string[]>([])
const busy = ref(false)
const space = computed(() => Math.max(0, props.building.personnelCapacity - props.building.personnel))
const offers = computed(() => {
  const org = admin.buildingType.get(props.building.typeId)?.org
  return (admin.choices?.trainings ?? []).filter((t) => t.org === org)
})
const valid = computed(() => Number.isInteger(count.value) && count.value >= 1 && count.value <= Math.min(50, space.value))
const names = (member: Member) => member.trainings.map((t) => trainingName(t, admin.choices?.trainings ?? [])).join(', ')

async function hire() {
  if (!valid.value) return
  busy.value = true
  if (await admin.run('Personal eingestellt', () => adminApi.addPersonnel(props.building.id, count.value, trainings.value))) emit('changed')
  busy.value = false
}
</script>

<template>
  <section class="box">
    <h2>{{ building.name }} <span class="muted">{{ building.personnel }} von {{ building.personnelCapacity }}</span></h2>
    <form v-if="editable" class="actions" @submit.prevent="hire">
      <label>Anzahl <input v-model.number="count" class="input count" type="number" min="1" :max="Math.min(50, space)" :disabled="!space" /></label>
      <label v-for="t in offers" :key="t.key" class="check"><input v-model="trainings" type="checkbox" :value="t.key" /> {{ t.name }}</label>
      <button class="btn" :disabled="busy || !valid">Einstellen</button>
    </form>
    <div v-if="members.length" class="scroll">
      <table class="table">
        <thead><tr><th v-if="editable">Wahl</th><th>Name</th><th>Ausbildungen</th><th>Lehrgang</th></tr></thead>
        <tbody>
          <tr v-for="member in members" :key="member.id">
            <td v-if="editable"><input v-model="selected" type="checkbox" :value="member.id" :aria-label="`${member.name} auswählen`" /></td>
            <td>{{ member.name }}</td>
            <td>{{ names(member) || '–' }}</td>
            <td>
              <template v-if="member.course">{{ trainingName(member.course, admin.choices?.trainings ?? []) }}<template v-if="member.courseEndsAt"> bis {{ formatStamp(member.courseEndsAt) }}</template></template>
              <template v-else>{{ member.tripVehicleId ? 'mit einem Fahrzeug unterwegs' : '–' }}</template>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="muted">Kein Personal.</p>
  </section>
</template>

<style scoped>
.count { width: 72px; padding: 4px 6px; }
</style>
