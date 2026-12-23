<script setup lang="ts">
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MeasureForm from '../../components/MeasureForm.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'

const props = defineProps<{ detail: PlayerDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()

async function takeBack(id: number) {
  if (await admin.run('Verwarnung zurückgenommen', () => adminApi.deleteWarning(props.detail.account.id, id))) emit('changed')
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Verwarnungen</h2>
      <div v-if="detail.warnings.length" class="scroll">
        <table class="table">
          <thead><tr><th>Zeit</th><th>Von</th><th>Begründung</th><th /></tr></thead>
          <tbody>
            <tr v-for="warning in detail.warnings" :key="warning.id">
              <td>{{ formatStamp(warning.createdAt) }}</td><td>{{ warning.adminName }}</td><td>{{ warning.reason }}</td>
              <td class="num"><ConfirmButton v-if="admin.can('MODERATION')" small title="Zurücknehmen" text="Die Verwarnung verschwindet aus dem Profil, im Audit-Log bleibt sie stehen." @confirm="takeBack(warning.id)">Zurücknehmen</ConfirmButton></td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="muted">Keine Verwarnungen.</p>
    </section>
    <section v-if="admin.can('MODERATION')" class="box">
      <h2>Maßnahme</h2>
      <MeasureForm :apply="(body) => adminApi.measure(detail.account.id, body)" @done="emit('changed')" />
    </section>
  </div>
</template>
