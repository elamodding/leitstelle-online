<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import type { InboxMessage } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const messages = ref<InboxMessage[]>()

/** Der ungelesene Zustand bleibt beim Öffnen sichtbar, gespeichert wird er als gelesen. */
async function load() {
  const list = await game.attempt(api.inbox)
  if (!list) return
  messages.value = list
  if (list.some((m) => !m.read)) await game.attempt(api.readInbox)
}
onMounted(load)
watch(() => game.inboxUnread, (now, before) => now > before && void load())

async function remove(id: number) {
  await game.attempt(async () => {
    await api.deleteInbox(id)
    messages.value = messages.value?.filter((m) => m.id !== id)
  })
}
</script>

<template>
  <BaseDialog title="Postfach" @close="emit('close')">
    <article v-for="message in messages" :key="message.id" :class="{ unread: !message.read }">
      <header>
        <h3>{{ message.title }}</h3>
        <span class="muted">{{ formatDateTime(message.createdAt) }}</span>
        <button class="btn btn-small" @click="remove(message.id)">Löschen</button>
      </header>
      <p>{{ message.text }}</p>
    </article>
    <p v-if="messages && !messages.length" class="empty">Keine Nachrichten.</p>
  </BaseDialog>
</template>

<style scoped>
article { padding: 10px 14px; border-bottom: 1px solid var(--line); border-left: 3px solid transparent; }
.unread { border-left-color: var(--brand-red); }
header { display: flex; align-items: center; gap: 12px; margin-bottom: 4px; }
h3 { margin-right: auto; font-size: 15px; }
p { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
