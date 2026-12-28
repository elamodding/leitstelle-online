<script setup lang="ts">
import { computed } from 'vue'
import { PROVIDERS } from '@/externalLogin'
import { formatNumber, formatRelative } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import FactTiles from '../../components/FactTiles.vue'
import { formatStamp, formatUntil, isActive } from '../../dates'
import { LOGIN_LABEL } from '../../labels'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'
import NotesForm from './NotesForm.vue'

const props = defineProps<{ detail: PlayerDetail; tabs: string[] }>()
const emit = defineEmits<{ changed: []; open: [key: string] }>()
const LATEST = 5
const admin = useAdmin()
const account = computed(() => props.detail.account)
const tiles = computed(() => {
  const d = props.detail
  const a = d.account
  return [
    { label: 'Credits', value: formatNumber(a.credits), note: a.social ? 'unbegrenzt, bleibt gleich' : undefined, to: 'bewegungen' },
    { label: 'Rang', value: rankAt(admin.ranks, a.rankPoints)?.name ?? '–', note: `${formatNumber(a.rankPoints)} Punkte`, to: 'konto' },
    { label: 'Gebäude', value: formatNumber(d.buildings.length), to: 'gebaeude' },
    { label: 'Fahrzeuge', value: formatNumber(d.vehicles.length), note: `${formatNumber(d.vehicles.filter((v) => v.missionId).length)} im Einsatz`, to: 'gebaeude/fahrzeuge' },
    { label: 'Personal', value: formatNumber(d.personnel.length), note: `${formatNumber(d.personnel.filter((m) => m.course).length)} im Lehrgang`, to: 'personal' },
    { label: 'Offene Einsätze', value: formatNumber(d.missions.length), to: 'einsaetze' },
    { label: 'Verwarnungen', value: formatNumber(d.warnings.length), to: 'moderation' },
    { label: 'Zuletzt aktiv', value: d.online ? 'online' : a.lastSeen ? formatRelative(a.lastSeen, Date.now()) : 'nie', note: a.lastSeen && formatStamp(a.lastSeen), to: 'anmeldungen' },
  ].map((tile) => (props.tabs.includes(tile.to.split('/')[0]!) ? tile : { ...tile, to: undefined }))
})
</script>

<template>
  <FactTiles :tiles="tiles" @open="emit('open', $event)" />
  <div class="boxes pairs">
    <section class="box">
      <h2>Fakten</h2>
      <dl class="facts">
        <dt>Nummer</dt><dd>{{ account.id }}</dd>
        <dt>E-Mail</dt><dd>{{ account.email ? `${account.email} (${account.emailVerified ? 'bestätigt' : 'nicht bestätigt'})` : '–' }}</dd>
        <dt>Anmeldung</dt><dd>{{ [account.password && 'Passwort', ...account.logins.map((l) => PROVIDERS[l])].filter(Boolean).join(', ') }}</dd>
        <dt>Zweiter Faktor</dt><dd>{{ account.secondFactor ? 'eingerichtet' : 'nicht eingerichtet' }}</dd>
        <dt>Registriert</dt><dd>{{ formatStamp(account.createdAt) }}</dd>
        <dt>Verbund</dt>
        <dd v-if="detail.alliance">
          <button v-if="admin.can('ALLIANCES')" type="button" class="link" @click="admin.go('verbuende', detail.alliance.id)">[{{ detail.alliance.tag }}] {{ detail.alliance.name }}</button>
          <template v-else>[{{ detail.alliance.tag }}] {{ detail.alliance.name }}</template>
          <span class="muted">{{ `, ${detail.alliance.rank.name}` }}</span>
        </dd>
        <dd v-else>–</dd>
        <dt>Sperre</dt>
        <dd v-if="account.bannedUntil"><span v-if="isActive(account.bannedUntil)" class="tag tag-bad">gesperrt</span> {{ formatUntil(account.bannedUntil) }}{{ isActive(account.bannedUntil) ? '' : ' (vorbei)' }}<template v-if="account.banReason">, „{{ account.banReason }}“</template></dd>
        <dd v-else>–</dd>
        <dt>Stumm</dt>
        <dd v-if="isActive(account.mutedUntil)"><span class="tag tag-bad">stumm</span> bis {{ formatStamp(account.mutedUntil!) }}</dd>
        <dd v-else>–</dd>
        <dt>Gleiche Adresse</dt>
        <dd v-if="detail.related.length">
          <button v-for="other in detail.related" :key="other.id" type="button" class="link other" @click="admin.go('spieler', other.id)">{{ other.name }}</button>
        </dd>
        <dd v-else>kein anderes Konto</dd>
      </dl>
    </section>
    <NotesForm v-if="admin.can('PLAYERS_ACCOUNT')" :account="account" @changed="emit('changed')" />
    <section class="box">
      <div class="actions head"><h2>Letzte Buchungen</h2><button type="button" class="btn btn-small" @click="emit('open', 'bewegungen')">Alle ansehen</button></div>
      <ul v-if="detail.transactions.length">
        <li v-for="t in detail.transactions.slice(0, LATEST)" :key="t.id">
          <span>{{ t.reason }}<small class="muted">{{ formatStamp(t.createdAt) }}</small></span>
          <b :class="t.amount < 0 ? 'amount-out' : 'amount-in'">{{ t.amount > 0 ? '+' : '' }}{{ formatNumber(t.amount) }}</b>
        </li>
      </ul>
      <p v-else class="muted">Noch keine.</p>
    </section>
    <section class="box">
      <div class="actions head"><h2>Letzte Anmeldungen</h2><button type="button" class="btn btn-small" @click="emit('open', 'anmeldungen')">Alle ansehen</button></div>
      <ul v-if="detail.logins.length">
        <li v-for="(login, i) in detail.logins.slice(0, LATEST)" :key="i">
          <span>{{ LOGIN_LABEL[login.kind] }}<small class="muted">{{ formatStamp(login.createdAt) }}</small></span><span class="muted">{{ login.ip }}</span>
        </li>
      </ul>
      <p v-else class="muted">Noch keine.</p>
    </section>
  </div>
</template>

<style scoped>
.head h2 { margin-right: auto; }
.pairs { grid-template-columns: repeat(auto-fit, minmax(min(480px, 100%), 1fr)); }
.other { margin-right: 10px; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li { display: flex; justify-content: space-between; gap: 12px; overflow-wrap: anywhere; }
li small { display: block; }
li b { font-weight: 600; white-space: nowrap; }
</style>
