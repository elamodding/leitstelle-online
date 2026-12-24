<script setup lang="ts">
import { computed } from 'vue'
import { formatNumber } from '@/lib/format'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { serverAddress, serviceRows } from '../../server'
import type { ServerFacts, ServerState } from '../../types'

const props = defineProps<{ state: ServerState; facts: ServerFacts; busy: boolean }>()
const emit = defineEmits<{ restart: [] }>()
const rows = computed(() => serviceRows(props.facts))
const gigabytes = (bytes: number) => formatNumber(Math.round(bytes / 2 ** 30))
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Dienste</h2>
      <dl class="facts">
        <template v-for="row in rows" :key="row.key">
          <dt>{{ row.label }}</dt><dd><span class="tag" :class="row.good ? 'tag-good' : 'tag-bad'">{{ row.state }}</span></dd>
        </template>
      </dl>
      <div class="actions">
        <ConfirmButton title="Neu starten" text="Spiel und Routing starten neu. Das Spiel ist dabei etwa eine Minute nicht erreichbar, bei großen Straßendaten länger. Niemand muss sich neu anmelden." :disabled="busy" @confirm="emit('restart')">Spiel neu starten</ConfirmButton>
      </div>
    </section>
    <section class="box">
      <h2>Überblick</h2>
      <dl class="facts">
        <dt>Version</dt><dd>{{ state.version }}</dd>
        <dt>Läuft seit</dt><dd>{{ formatStamp(state.startedAt) }}</dd>
        <dt>Spieler online</dt><dd>{{ formatNumber(state.online) }}</dd>
        <dt>Adresse</dt><dd>{{ serverAddress(facts.domain, facts.port, facts.tls) }}</dd>
        <dt>Arbeitsspeicher</dt><dd>{{ formatNumber(facts.ramGb) }} GB</dd>
        <dt>Festplatte</dt><dd>{{ gigabytes(facts.diskFree) }} von {{ gigabytes(facts.diskTotal) }} GB frei</dd>
      </dl>
    </section>
  </div>
</template>
