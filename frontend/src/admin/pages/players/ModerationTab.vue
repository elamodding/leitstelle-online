<script setup lang="ts">
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MeasureForm from '../../components/MeasureForm.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'
import BanForm from './BanForm.vue'
import MessageForm from './MessageForm.vue'
import MuteForm from './MuteForm.vue'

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
      <h2>Verwarnungen ({{ detail.warnings.length }})</h2>
      <ul v-if="detail.warnings.length">
        <li v-for="warning in detail.warnings" :key="warning.id">
          <span>{{ warning.reason }}<small class="muted">{{ formatStamp(warning.createdAt) }}, {{ warning.adminName }}</small></span>
          <ConfirmButton v-if="admin.can('MODERATION_REPORTS')" small title="Zurücknehmen" text="Die Verwarnung verschwindet aus dem Profil, im Audit-Log bleibt sie stehen." @confirm="takeBack(warning.id)">Zurücknehmen</ConfirmButton>
        </li>
      </ul>
      <p v-else class="muted">Keine Verwarnungen.</p>
    </section>
    <section v-if="admin.can('MODERATION_REPORTS')" class="box">
      <h2>Maßnahme verhängen</h2>
      <p class="muted">Der Spieler bekommt die Begründung ins Postfach.</p>
      <MeasureForm :apply="(body) => adminApi.measure(detail.account.id, body)" @done="emit('changed')" />
    </section>
    <template v-if="admin.can('PLAYERS_ACCOUNT')">
      <BanForm :account="detail.account" :self="detail.account.id === admin.session?.id" @changed="emit('changed')" />
      <MuteForm :account="detail.account" @changed="emit('changed')" />
    </template>
    <MessageForm v-if="admin.can('PLAYERS_MESSAGE')" :id="detail.account.id" />
  </div>
</template>

<style scoped>
ul { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
li { display: flex; align-items: start; justify-content: space-between; gap: 10px; padding-top: 8px; border-top: 1px solid var(--line); overflow-wrap: anywhere; }
li small { display: block; }
li :deep(.btn) { flex: none; }
</style>
