<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { nextRank, rankAt } from '@/lib/ranks'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { Account } from '../../types'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const points = ref<number | ''>(props.account.rankPoints)
const reason = ref('')
const busy = ref(false)
const current = computed(() => rankAt(admin.ranks, props.account.rankPoints))
const next = computed(() => nextRank(admin.ranks, props.account.rankPoints))
const chosen = computed(() => (points.value === '' ? undefined : rankAt(admin.ranks, points.value)))
const valid = computed(() => points.value !== '' && Number.isInteger(points.value) && points.value >= 0 && reason.value.trim() !== '')

async function save() {
  if (!valid.value || points.value === '') return
  const value = points.value
  busy.value = true
  if (await admin.run('Rang geändert', () => adminApi.setRankPoints(props.account.id, value, reason.value.trim()))) {
    reason.value = ''
    emit('changed')
  }
  busy.value = false
}
</script>

<template>
  <form class="box" @submit.prevent="save">
    <h2>Rang</h2>
    <p>
      {{ current?.icon }} <strong>{{ current?.name }}</strong> mit {{ formatNumber(account.rankPoints) }} Punkten<template v-if="next">, nächster Rang
        {{ next.name }} ab {{ formatNumber(next.points) }}</template>
    </p>
    <div class="fields">
      <label class="field">Auf diesen Rang setzen
        <select class="input" :value="chosen?.points" @change="points = Number(($event.target as HTMLSelectElement).value)">
          <option v-for="r in admin.ranks" :key="r.id" :value="r.points">{{ r.icon }} {{ r.name }}</option>
        </select>
      </label>
      <label class="field">Punkte <input v-model.number="points" class="input" type="number" min="0" max="1000000000000" step="1" required /></label>
      <label class="field full">Begründung (Pflicht) <input v-model="reason" class="input" maxlength="200" required /></label>
    </div>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !valid || points === account.rankPoints">Speichern</button>
      <span class="muted">Prämien gibt es dafür nicht.</span>
    </div>
  </form>
</template>
