<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { Release } from '../../types'

defineProps<{ version: string; busy: boolean }>()
const emit = defineEmits<{ start: [] }>()
const admin = useAdmin()
const release = ref<Release>()
const checking = ref(false)
/** Ohne die Zeichen, die in Markdown nur der Gestaltung dienen. */
const notes = computed(() => release.value?.notes.trim().replace(/^#+ /gm, '').replace(/\*\*|`/g, ''))

async function check(fresh: boolean) {
  checking.value = true
  release.value = await admin.attempt(() => adminApi.release(fresh)) ?? release.value
  checking.value = false
}
onMounted(() => check(false))
</script>

<template>
  <section class="box">
    <h2>Updates</h2>
    <p>Installiert ist Version {{ version }}.
      <template v-if="release?.newer && release.latest !== version">Neu ist Version {{ release.latest }} vom {{ formatStamp(release.publishedAt) }}.</template>
      <template v-else-if="release">Das ist die neueste Version, geprüft am {{ formatStamp(release.checkedAt) }}.</template>
    </p>
    <p class="muted">Der Server kann fertige Updates nachts von selbst installieren. Uhrzeit und Schalter stehen unter „System“ → „Updates“.</p>
    <div class="actions">
      <ConfirmButton
        v-if="release?.newer && release.latest !== version" title="Update starten" :disabled="busy"
        text="Der Server legt ein Backup an, lädt die neue Version von GitHub und startet das Spiel neu. Es ist dabei einige Minuten nicht erreichbar, mit neuen Straßendaten auch länger. Startet die neue Version nicht, kommt die alte zurück."
        @confirm="emit('start')"
      >
        Version {{ release.latest }} installieren
      </ConfirmButton>
      <button class="btn" :disabled="checking" @click="check(true)">Nach Updates suchen</button>
    </div>
    <template v-if="release?.newer && release.notes">
      <h3>Was sich ändert</h3>
      <pre>{{ notes }}</pre>
    </template>
  </section>
</template>

<style scoped>
pre { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; font: inherit; font-size: 13px; }
</style>
