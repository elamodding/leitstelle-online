<script setup lang="ts">
import { computed } from 'vue'
import { rankLabel } from '@/lib/alliance'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp, formatUntil } from '../../dates'
import { useAdmin } from '../../store'
import { PROVIDERS } from '@/externalLogin'
import type { PlayerDetail } from '../../types'
import LoginForm from './LoginForm.vue'
import MessageForm from './MessageForm.vue'
import MoneyForm from './MoneyForm.vue'
import RankForm from './RankForm.vue'
import RestrictForm from './RestrictForm.vue'
import SocialForm from './SocialForm.vue'

const props = defineProps<{ detail: PlayerDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const account = computed(() => props.detail.account)
const self = computed(() => account.value.id === admin.session?.id)

async function remove() {
  if (await admin.run('Konto gelöscht', () => adminApi.deletePlayer(account.value.id))) admin.go('spieler')
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Fakten</h2>
      <dl class="facts">
        <dt>Nummer</dt><dd>{{ account.id }}</dd>
        <dt>E-Mail</dt><dd>{{ account.email ? `${account.email} (${account.emailVerified ? 'bestätigt' : 'nicht bestätigt'})` : '–' }}</dd>
        <dt>Anmeldung</dt><dd>{{ [account.password && 'Passwort', ...account.logins.map((l) => PROVIDERS[l])].filter(Boolean).join(', ') }}</dd>
        <dt>Credits</dt><dd>{{ formatNumber(account.credits) }}<template v-if="account.social"> (unbegrenzt, bleibt gleich)</template></dd>
        <dt>Rangpunkte</dt><dd>{{ formatNumber(account.rankPoints) }}</dd>
        <dt>Registriert</dt><dd>{{ formatStamp(account.createdAt) }}</dd>
        <dt>Zuletzt aktiv</dt><dd>{{ account.lastSeen ? formatStamp(account.lastSeen) : '–' }}</dd>
        <dt>Sperre</dt><dd>{{ account.bannedUntil ? formatUntil(account.bannedUntil) : '–' }}<template v-if="account.banReason"> ({{ account.banReason }})</template></dd>
        <dt>Stumm bis</dt><dd>{{ account.mutedUntil ? formatStamp(account.mutedUntil) : '–' }}</dd>
        <dt>Zweiter Faktor</dt><dd>{{ account.secondFactor ? 'eingerichtet' : 'nicht eingerichtet' }}</dd>
        <dt>Verbund</dt>
        <dd v-if="detail.alliance">
          <button v-if="admin.can('ALLIANCES')" type="button" class="link" @click="admin.go('verbuende', detail.alliance.id)">[{{ detail.alliance.tag }}] {{ detail.alliance.name }}</button>
          <template v-else>[{{ detail.alliance.tag }}] {{ detail.alliance.name }}</template>
          <span class="muted">{{ `, ${rankLabel(detail.alliance.rank)}` }}</span>
        </dd>
        <dd v-else>–</dd>
      </dl>
    </section>
    <SocialForm v-if="admin.can('PLAYERS_MONEY')" :account="account" @changed="emit('changed')" />
    <MoneyForm v-if="admin.can('PLAYERS_MONEY') && !account.social" :account="account" @changed="emit('changed')" />
    <RankForm v-if="admin.can('PLAYERS_MONEY')" :account="account" @changed="emit('changed')" />
    <RestrictForm v-if="admin.can('PLAYERS_ACCOUNT')" :account="account" :self="self" @changed="emit('changed')" />
    <LoginForm v-if="admin.can('PLAYERS_LOGIN') || admin.isOwner" :account="account" @changed="emit('changed')" />
    <MessageForm v-if="admin.can('PLAYERS_ACCOUNT')" :id="account.id" />
    <section v-if="admin.can('PLAYERS_DELETE') && !self" class="box">
      <h2>Konto löschen</h2>
      <p class="muted">Endgültig, mit allen Gebäuden, Fahrzeugen und Daten.</p>
      <div class="actions">
        <ConfirmButton title="Konto löschen" :text="`Konto „${account.name}“ endgültig löschen?`" :word="account.name" @confirm="remove">Konto löschen</ConfirmButton>
      </div>
    </section>
  </div>
</template>
