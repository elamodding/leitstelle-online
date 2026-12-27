<script setup lang="ts">
import { computed } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'
import LoginForm from './LoginForm.vue'
import MoneyForm from './MoneyForm.vue'
import RankForm from './RankForm.vue'
import SocialForm from './SocialForm.vue'

const props = defineProps<{ detail: PlayerDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const account = computed(() => props.detail.account)

async function remove() {
  if (await admin.run('Konto gelöscht', () => adminApi.deletePlayer(account.value.id))) admin.go('spieler')
}
</script>

<template>
  <div class="boxes">
    <MoneyForm v-if="admin.can('PLAYERS_MONEY') && !account.social" :account="account" @changed="emit('changed')" />
    <RankForm v-if="admin.can('PLAYERS_MONEY')" :account="account" @changed="emit('changed')" />
    <LoginForm v-if="admin.can('PLAYERS_LOGIN') || admin.isOwner" :account="account" @changed="emit('changed')" />
    <SocialForm v-if="admin.can('PLAYERS_MONEY')" :account="account" @changed="emit('changed')" />
    <section v-if="admin.can('PLAYERS_DELETE') && account.id !== admin.session?.id" class="box">
      <h2>Konto löschen</h2>
      <p class="muted">Endgültig, mit allen Gebäuden, Fahrzeugen und Daten.</p>
      <div class="actions">
        <ConfirmButton title="Konto löschen" :text="`Konto „${account.name}“ endgültig löschen?`" :word="account.name" @confirm="remove">Konto löschen</ConfirmButton>
      </div>
    </section>
  </div>
</template>
