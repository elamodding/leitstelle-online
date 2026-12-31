<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import { formatStamp, fromLocalInput, isActive } from '../dates'
import { LOGIN_LABEL, SUSPICION_LABEL } from '../labels'
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import { useTyping } from '../lists'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import { deviceName } from '../deviceName'
import type { Address, IpBlock, Login, LoginKind, Suspicion } from '../types'

const PAGE = 100
const admin = useAdmin()
const { tabs, tab, open } = useTab('sicherheit')
const suspicions = ref<Suspicion[]>()
const addresses = ref<Address[]>()
const logins = ref<Login[]>()
const more = ref(false)
const blocks = ref<IpBlock[]>()
const filter = reactive({ q: '', kind: '' as LoginKind | '' })
/** Nach Art des Hinweises geordnet, sonst steht dieselbe Überschrift hundertmal untereinander. */
const found = computed(() => [...new Set(suspicions.value?.map((s) => s.kind))].map((kind) => ({ kind, items: suspicions.value!.filter((s) => s.kind === kind) })))
let latest = 0
let active: { q: string; kind?: LoginKind } = { q: '' }
const form = reactive({ network: '', reason: '', until: '' })

async function loadLogins(append = false) {
  const wanted = ++latest
  if (!append) active = { q: filter.q.trim(), kind: filter.kind || undefined }
  const page = await admin.attempt(() => adminApi.logins({ ...active, before: append ? logins.value?.at(-1)?.id : undefined }))
  if (!page || wanted !== latest) return
  logins.value = append ? [...(logins.value ?? []), ...page] : page
  more.value = page.length === PAGE
}
const now = useTyping(() => filter.q, loadLogins)
async function load() {
  if (tab.value === 'auffaelligkeiten') suspicions.value = await admin.attempt(adminApi.suspicions) ?? suspicions.value
  else if (tab.value === 'adressen') addresses.value = await admin.attempt(adminApi.addresses) ?? addresses.value
  else if (tab.value === 'anmeldungen') await loadLogins()
  else blocks.value = await admin.attempt(adminApi.blocks) ?? blocks.value
}
onMounted(load)
watch(tab, load)

async function block() {
  const result = await admin.attempt(() => adminApi.block(form.network.trim(), form.reason.trim(), fromLocalInput(form.until)))
  if (!result) return
  blocks.value = result
  Object.assign(form, { network: '', reason: '', until: '' })
  admin.notify('Adresse gesperrt')
}
async function unblock(id: number) {
  blocks.value = await admin.attempt(() => adminApi.unblock(id)) ?? blocks.value
}
/** Bei IPv6 gehört einem Anschluss ein ganzes /64, eine einzelne Adresse zu sperren wäre wirkungslos. */
function prepareBlock(ip: string) {
  form.network = ip.includes(':') && !ip.includes('/') ? `${ip}/64` : ip
  open('sperrliste')
}
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="tabs" :tab="tab" @open="open($event as typeof tab)" />

    <template v-if="tab === 'auffaelligkeiten'">
      <p class="muted">Ein Treffer ist nur ein Anlass zum Nachsehen, kein Beweis. Das Spiel bestraft niemanden von selbst.</p>
      <div v-if="suspicions?.length" class="scroll">
        <table class="table">
          <thead><tr><th>Spieler</th><th>Einzelheiten</th></tr></thead>
          <tbody>
            <template v-for="group in found" :key="group.kind">
            <tr class="group"><th colspan="2">{{ SUSPICION_LABEL[group.kind] }} <b class="count soft">{{ group.items.length }}</b></th></tr>
            <tr v-for="(s, i) in group.items" :key="i">
              <td><button v-if="admin.can('PLAYERS_VIEW')" class="link" @click="admin.go('spieler', s.userId)">{{ s.name }}</button><template v-else>{{ s.name }}</template></td>
              <td>{{ s.detail }}</td>
            </tr>
            </template>
          </tbody>
        </table>
      </div>
      <EmptyNote v-else-if="suspicions" icon="shield" title="Zurzeit fällt nichts auf" />
    </template>

    <template v-else-if="tab === 'adressen'">
      <p class="muted">Adressen mit mehreren Konten oder vielen Fehlversuchen in den letzten 30 Tagen stehen oben. Familien, Wohnheime und Mobilfunk teilen sich oft eine Adresse.</p>
      <div class="scroll">
        <table class="table">
          <thead><tr><th>Adresse</th><th>Konten</th><th class="num">Fehlversuche</th><th>Geräte</th><th>Zuletzt</th><th /></tr></thead>
          <tbody>
            <tr v-for="a in addresses" :key="a.ip">
              <td>{{ a.ip }}</td>
              <td><span v-for="account in a.accounts" :key="account.id" class="account"><button v-if="admin.can('PLAYERS_VIEW')" class="link" @click="admin.go('spieler', account.id)">{{ account.name }}</button><template v-else>{{ account.name }}</template><span v-if="isActive(account.bannedUntil)" class="tag tag-bad">gesperrt</span></span></td>
              <td class="num">{{ formatNumber(a.failed) }}</td><td class="devices"><span v-for="name in [...new Set(a.devices.map(deviceName))]" :key="name" class="tag" :title="a.devices.filter((d) => deviceName(d) === name).join('\n')">{{ name }}</span></td><td>{{ formatStamp(a.lastSeen) }}</td>
              <td><button v-if="admin.can('SECURITY_BLOCK')" class="btn btn-small" :aria-label="`${a.ip} sperren`" @click="prepareBlock(a.ip)">Sperren …</button></td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <template v-else-if="tab === 'anmeldungen'">
      <form class="filters" @submit.prevent="now">
        <select v-model="filter.kind" class="input" aria-label="Art" @change="loadLogins()"><option value="">Alle Arten</option><option v-for="(label, key) in LOGIN_LABEL" :key="key" :value="key">{{ label }}</option></select>
        <input v-model="filter.q" class="input" type="search" placeholder="Spieler oder Adresse" aria-label="Anmeldungen durchsuchen" />
      </form>
      <div class="scroll">
        <table class="table">
          <thead><tr><th>Zeit</th><th>Art</th><th>Spieler</th><th>Adresse</th><th>Gerät</th></tr></thead>
          <tbody>
            <tr v-for="login in logins" :key="login.id">
              <td>{{ formatStamp(login.createdAt) }}</td><td>{{ LOGIN_LABEL[login.kind] }}</td><td><button v-if="login.userId && admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', login.userId)">{{ login.player }}</button><template v-else>{{ login.player ?? 'unbekannter Name' }}</template></td>
              <td>{{ login.ip }} <button v-if="admin.can('SECURITY_BLOCK')" class="btn btn-small" :aria-label="`${login.ip} sperren`" @click="prepareBlock(login.ip)">Sperren …</button></td><td :title="login.userAgent">{{ login.userAgent ? deviceName(login.userAgent) : '–' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <EmptyNote v-if="logins && !logins.length" icon="search" title="Keine Anmeldungen gefunden" />
      <p v-if="more" class="empty"><button class="btn" @click="loadLogins(true)">Ältere laden</button></p>
    </template>

    <template v-else>
      <form v-if="admin.can('SECURITY_BLOCK')" class="box" @submit.prevent="block">
        <p class="muted">Eine Adresse oder ein Netz wie 203.0.113.0/24, bei IPv6 am besten das /64 des Anschlusses. Teammitglieder kommen trotz Sperre hinein. Bei Mobilfunk trifft eine Sperre auch Unbeteiligte.</p>
        <div class="fields">
          <label class="field">Adresse oder Netz <input v-model="form.network" class="input" maxlength="50" required /></label>
          <label class="field">Bis, leer = dauerhaft <input v-model="form.until" class="input" type="datetime-local" /></label>
          <label class="field full">Grund <input v-model="form.reason" class="input" maxlength="200" required /></label>
        </div>
        <div class="actions"><button class="btn btn-primary">Sperren</button></div>
      </form>
      <div v-if="blocks?.length" class="scroll">
        <table class="table">
          <thead><tr><th>Adresse</th><th>Grund</th><th>Bis</th><th>Von</th><th /></tr></thead>
          <tbody>
            <tr v-for="b in blocks" :key="b.id">
              <td>{{ b.network }}</td><td>{{ b.reason }}</td><td>{{ b.untilAt ? formatStamp(b.untilAt) : 'dauerhaft' }}</td><td>{{ b.createdBy }}, {{ formatStamp(b.createdAt) }}</td>
              <td class="num"><ConfirmButton v-if="admin.can('SECURITY_BLOCK')" small title="Aufheben" :text="`Sperre für ${b.network} aufheben?`" @confirm="unblock(b.id)">Aufheben</ConfirmButton></td>
            </tr>
          </tbody>
        </table>
      </div>
      <EmptyNote v-else-if="blocks" icon="shield" title="Keine Adresse gesperrt" />
    </template>
  </section>
</template>

<style scoped>
.account { display: inline-flex; align-items: center; gap: 4px; margin-right: 10px; }
.devices .tag { margin-right: 4px; }
.group th { padding-top: 14px; color: #fff; }
</style>
