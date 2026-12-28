<script setup lang="ts">
import { formatStamp, formatUntil, isActive } from '../../dates'
import EmptyNote from '../../components/EmptyNote.vue'
import { LOGIN_LABEL } from '../../labels'
import { useAdmin } from '../../store'
import { deviceName } from '../../deviceName'
import type { PlayerDetail } from '../../types'

defineProps<{ logins: PlayerDetail['logins']; related: PlayerDetail['related'] }>()
const admin = useAdmin()
</script>

<template>
  <div class="logins">
    <section class="box">
      <h2>Verwandte Konten <span class="muted">gleiche IP</span></h2>
      <div v-if="related.length" class="scroll">
        <table class="table">
          <thead><tr><th>Name</th><th>IP-Adressen</th><th>Sperre</th></tr></thead>
          <tbody>
            <tr v-for="other in related" :key="other.id">
              <td><button type="button" class="link" @click="admin.go('spieler', other.id)">{{ other.name }}</button></td>
              <td>{{ other.ips.join(', ') }}</td>
              <td><span v-if="other.bannedUntil && isActive(other.bannedUntil)" class="tag tag-bad">{{ formatUntil(other.bannedUntil) }}</span><template v-else>–</template></td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="muted">Keine.</p>
    </section>
    <div v-if="logins.length" class="scroll">
      <table class="table">
        <thead><tr><th>Zeit</th><th>Art</th><th>IP</th><th>Gerät</th></tr></thead>
        <tbody>
          <tr v-for="(login, i) in logins" :key="i">
            <td>{{ formatStamp(login.createdAt) }}</td>
            <td><span class="tag" :class="{ 'tag-bad': login.kind === 'FAILED' }">{{ LOGIN_LABEL[login.kind] }}</span></td>
            <td>{{ login.ip }}</td>
            <td class="muted" :title="login.userAgent">{{ login.userAgent ? deviceName(login.userAgent) : '–' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-else icon="person" title="Noch keine Anmeldungen" />
  </div>
</template>

<style scoped>
.logins { display: grid; gap: 14px; }
</style>
