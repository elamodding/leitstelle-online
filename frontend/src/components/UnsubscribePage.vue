<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { savedText } from '@/newsletter'
import MessagePage from './MessagePage.vue'

/** Ziel des Links in jedem Newsletter. Erst der Knopf bestellt ab, denn manche Mailserver öffnen Links zur Prüfung. */
const props = defineProps<{ token: string }>()
const emit = defineEmits<{ done: [] }>()
const loss = ref(0)
const text = ref('')
const failed = ref('')
const ready = ref(false)
const busy = ref(false)

async function act(action: () => Promise<void>) {
  busy.value = true
  failed.value = ''
  try {
    await action()
  } catch (e) {
    failed.value = e instanceof Error ? e.message : 'Das hat nicht geklappt.'
  }
  busy.value = false
}
onMounted(() => act(async () => {
  loss.value = (await api.newsletterLoss(props.token)).credits
  ready.value = true
}))
const leave = () => act(async () => {
  text.value = savedText(false, -(await api.leaveNewsletter(props.token)).credits)
})
</script>

<template>
  <MessagePage title="Newsletter abbestellen">
    <span v-if="failed" role="alert">{{ failed }}</span>
    <span v-else-if="text" role="status">{{ text }}</span>
    <template v-else-if="ready">
      Danach bekommst du keine Newsletter mehr. Im Spiel kannst du ihn jederzeit wieder aktivieren.
      <strong v-if="loss" class="loss">Du hast ihn erst vor Kurzem aktiviert. Bestellst du ihn jetzt ab, werden dir die {{ formatNumber(loss) }} Credits wieder abgezogen, auch wenn dein Konto dadurch ins Minus rutscht.</strong>
    </template>
    <span class="buttons">
      <button v-if="ready && !text" class="btn btn-primary" :disabled="busy" @click="leave">Abbestellen</button>
      <button class="btn" @click="emit('done')">{{ text || !ready ? 'Zum Spiel' : 'Behalten und zum Spiel' }}</button>
    </span>
  </MessagePage>
</template>

<style scoped>
.loss { display: block; max-width: 520px; margin: 12px auto 0; color: var(--text); }
.buttons { display: flex; flex-wrap: wrap; justify-content: center; gap: 10px; margin-top: 18px; }
</style>
