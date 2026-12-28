<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ApiError, request } from '@/lib/api'
import { euro } from './goal'
import type { PayPalResult } from './types'

/** Nach der Rückkehr von PayPal. Erst jetzt wird abgebucht, deshalb bleibt die Adresse stehen, bis das Ergebnis klar ist. */
const { order } = defineProps<{ order: string | null }>()
const title = ref('')
const text = ref('')
const busy = ref(false)
const retry = ref(false)
const page = ref('')

function show(head: string, body: string) {
  title.value = head
  text.value = body
  history.replaceState(null, '', '/')
}
async function finish() {
  busy.value = true
  retry.value = false
  try {
    const { status, cents, url } = await request<PayPalResult>('POST', '/api/v1/donation/paypal/finish', { order })
    const sum = cents ? ` von ${euro(cents)}` : ''
    if (status === 'DONE') show('Danke für deine Spende!', `Deine Spende${sum} ist angekommen. PayPal schickt dir eine Bestätigung per E-Mail.`)
    else if (status === 'PENDING') show('Danke für deine Spende!', `Deine Spende${sum} ist unterwegs, aber noch nicht gutgeschrieben. Den Stand siehst du in deinem PayPal-Konto.`)
    else if (status === 'DECLINED') show('Die Zahlung hat nicht geklappt', 'PayPal konnte den Betrag nicht abbuchen. Wähle unten noch einmal einen Betrag und bei PayPal eine andere Zahlungsart.')
    else if (status === 'ACTION' && url) {
      title.value = 'Noch eine Freigabe nötig'
      text.value = 'PayPal möchte, dass du die Zahlung noch einmal freigibst. Bis jetzt wurde nichts abgebucht.'
      page.value = url
    } else show('Noch nichts abgebucht', 'Du hast die Spende bei PayPal nicht bestätigt. Wenn du möchtest, fang unten noch einmal an.')
  } catch (e) {
    const known = e instanceof ApiError
    if (known && [400, 404, 409].includes(e.status)) show('Das ließ sich nicht prüfen', e.message)
    else {
      title.value = 'Noch keine Antwort'
      text.value = known ? e.message : 'Der Server antwortet gerade nicht.'
      retry.value = true
    }
  }
  busy.value = false
}
onMounted(() => (order ? finish() : show('Spende abgebrochen', 'Es wurde nichts abgebucht.')))
</script>

<template>
  <section class="sheet result" role="status">
    <p v-if="busy">Deine Spende wird bei PayPal abgeschlossen. Bitte lass die Seite offen …</p>
    <template v-else>
      <h2>{{ title }}</h2>
      <p>{{ text }}</p>
      <div v-if="retry" class="actions"><button type="button" class="btn btn-primary" @click="finish">Noch einmal versuchen</button></div>
      <div v-if="page" class="actions"><a class="btn btn-primary" :href="page">Weiter zu PayPal</a></div>
    </template>
  </section>
</template>

<style scoped>
.result { display: grid; gap: 10px; padding: 16px; border-left: 4px solid var(--brand-red); }
h2 { font-size: 24px; }
</style>
