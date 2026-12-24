<script setup lang="ts">
import { computed, ref } from 'vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { serverAddress } from '../../server'
import type { ServerFacts } from '../../types'

const props = defineProps<{ facts: ServerFacts; busy: boolean }>()
const emit = defineEmits<{ save: [{ domain: string; email: string; port: number }] }>()
const domain = ref(props.facts.domain)
const email = ref(props.facts.email)
const port = ref(props.facts.port)
const plain = computed(() => domain.value.trim().replace(/^https?:\/\//, '').replace(/\/.*$/, '').toLowerCase())
const valid = computed(() => (port.value === 80 || (port.value >= 1024 && port.value <= 65535)) && (!plain.value || email.value.includes('@')))
const same = computed(() => plain.value === props.facts.domain && port.value === props.facts.port)
const text = computed(() => (same.value
  ? 'Der Server richtet Dienste, Webserver, Zertifikat und Rechte mit den jetzigen Angaben neu ein. Der Spielstand bleibt.'
  : `Danach ist das Spiel unter ${serverAddress(plain.value, port.value, true)} erreichbar, unter der bisherigen Adresse womöglich nicht mehr. Dort meldest du dich neu an. Klappt das nicht, stellst du es auf dem Server mit „install.sh --repair“ zurück (siehe INSTALL.md).`)
  + ' Das Spiel ist kurz nicht erreichbar.')
</script>

<template>
  <section class="box">
    <h2>Domain und HTTPS</h2>
    <dl class="facts">
      <dt>Zurzeit</dt><dd>{{ serverAddress(facts.domain, facts.port, facts.tls) }}</dd>
      <dt>Verschlüsselung</dt>
      <dd>
        <template v-if="facts.tls">aktiv<template v-if="facts.certificateUntil">, Zertifikat bis {{ formatStamp(facts.certificateUntil) }}, verlängert sich von selbst</template></template>
        <template v-else-if="facts.domain && facts.port !== 80">übernimmt dein vorhandener Proxy</template>
        <template v-else>keine, Passwörter gehen unverschlüsselt über das Netz</template>
      </dd>
    </dl>
    <form class="form" @submit.prevent>
      <div class="fields">
        <label class="field">Domain (leer: nur IP-Adresse) <input v-model.trim="domain" class="input" placeholder="spiel.example.de" maxlength="200" autocomplete="off" /></label>
        <label class="field">E-Mail für das Zertifikat <input v-model.trim="email" class="input" type="email" maxlength="200" autocomplete="off" :required="!!plain" /></label>
        <label class="field">Port <input v-model.number="port" class="input" type="number" min="80" max="65535" required /></label>
      </div>
      <p class="muted">Bevor du eine Domain einträgst, muss beim Anbieter der Domain ein A-Eintrag auf die IP-Adresse dieses Servers zeigen. Port 80 heißt: Der Server übernimmt 80 und 443 selbst und holt das Zertifikat. Einen anderen Port wie 8090 brauchst du nur, wenn schon ein anderer Webserver läuft, der das HTTPS übernimmt.</p>
      <div class="actions">
        <ConfirmButton :title="same ? 'Neu einrichten' : 'Adresse ändern'" :text="text" :word="same ? undefined : 'ADRESSE'" :disabled="busy || !valid" @confirm="emit('save', { domain: plain, email, port })">
          {{ same ? 'Neu einrichten und reparieren' : 'Adresse ändern' }}
        </ConfirmButton>
      </div>
    </form>
  </section>
</template>

<style scoped>
.form { padding: 0; }
</style>
