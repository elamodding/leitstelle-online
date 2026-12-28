<script setup lang="ts">
import { onMounted, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { adminApi } from '../api'
import { formatStamp } from '../dates'
import { deviceName } from '../deviceName'
import { useAdmin } from '../store'
import type { AdminDevice } from '../types'

const emit = defineEmits<{ close: [] }>()
const admin = useAdmin()
const devices = ref<AdminDevice[]>()
const load = async () => { devices.value = await admin.attempt(adminApi.devices) ?? devices.value }
onMounted(load)
async function forget(id?: number) {
  if (await admin.run(id === undefined ? 'Alle Geräte abgemeldet' : 'Gerät abgemeldet', () => adminApi.forgetDevice(id))) await load()
}
</script>

<template>
  <BaseDialog title="Gemerkte Geräte" @close="emit('close')">
    <div class="form">
      <p class="muted">Hier öffnet sich die Verwaltung ohne neuen Code. Merken lässt sich ein Gerät mit dem Haken bei der Eingabe des Codes. Ein neues Passwort, ein anderer Rang oder ein neu eingerichteter zweiter Faktor meldet alle ab.</p>
      <ul v-if="devices?.length">
        <li v-for="device in devices" :key="device.id">
          <div>
            <strong :title="device.userAgent">{{ deviceName(device.userAgent) }}</strong> <span v-if="device.current" class="tag tag-good">dieses Gerät</span>
            <p class="muted">Zuletzt {{ formatStamp(device.lastUsedAt) }} von {{ device.ip }}. Gilt bis {{ formatStamp(device.expiresAt) }}.</p>
          </div>
          <button class="btn btn-small" :aria-label="`${deviceName(device.userAgent)} abmelden`" @click="forget(device.id)">Abmelden</button>
        </li>
      </ul>
      <p v-else-if="devices" class="empty">Zurzeit ist kein Gerät gemerkt.</p>
    </div>
    <template #footer>
      <button v-if="devices && devices.length > 1" class="btn" @click="forget()">Alle abmelden</button>
      <button class="btn btn-primary" @click="emit('close')">Fertig</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
ul { list-style: none; margin: 0; padding: 0; }
li { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 10px 0; border-top: 1px solid var(--line); }
li p { margin: 3px 0 0; font-size: 13px; }
</style>
