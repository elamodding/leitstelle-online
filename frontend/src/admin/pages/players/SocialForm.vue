<script setup lang="ts">
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { Account } from '../../types'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()

async function set(social: boolean) {
  const done = social ? 'Ist jetzt ein Social-Media-Account' : 'Ist wieder ein normaler Account'
  if (await admin.run(done, () => adminApi.setSocial(props.account.id, social))) emit('changed')
}
</script>

<template>
  <section class="box">
    <h2>Social-Media-Account</h2>
    <p v-if="account.social">Dieser Account hat unbegrenzt Geld, sein Guthaben bleibt gleich. Er gehört keinem Verbund an, nimmt nicht an globalen Einsätzen teil, zählt in keiner Statistik und kann in einer temporären Sitzung mit einer Kopie anderer Accounts spielen.</p>
    <p v-else class="muted">Für Videos und Bilder: unbegrenzt Geld, ohne dass sich das Guthaben ändert, kein Verbund, keine globalen Einsätze, keine Statistik. Der Account verlässt dabei seinen Verbund.</p>
    <div class="actions">
      <ConfirmButton v-if="account.social" title="Status entfernen" :text="`${account.name} zahlt und verdient danach wieder ganz normal. Was der Account ohne Bezahlung gebaut und gekauft hat, behält er, und beim Verkaufen bekommt er dafür echte Credits. Soll das nicht sein, setze ihn danach zurück.`" @confirm="set(false)">Status entfernen</ConfirmButton>
      <ConfirmButton v-else title="Umstellen" :text="`${account.name} hat danach unbegrenzt Geld, verlässt den Verbund, nimmt nicht mehr an globalen Einsätzen teil und zählt in keiner Statistik mehr. Das lässt sich wieder ändern.`" @confirm="set(true)">Zum Social-Media-Account machen</ConfirmButton>
    </div>
  </section>
</template>
