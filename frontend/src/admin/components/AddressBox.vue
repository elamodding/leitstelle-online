<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import type { SubsiteState } from '../types'
import { useUnsaved } from '../unsaved'

/** Adresse einer Website neben dem Spiel, für alle gleich. */
const props = defineProps<{ site: SubsiteState; save: (body: { address: string; shown: string }) => Promise<unknown>; check: () => Promise<SubsiteState> }>()
const emit = defineEmits<{ saved: []; checked: [SubsiteState] }>()
const admin = useAdmin()
const busy = ref(false)
const form = reactive({ address: '', shown: 'AUTO' as SubsiteState['shown'] })
watch([() => props.site.typed, () => props.site.shown], () => Object.assign(form, { address: props.site.typed, shown: props.site.shown }), { immediate: true })
const changed = computed(() => form.address.trim() !== props.site.typed || form.shown !== props.site.shown)
useUnsaved(() => changed.value)

async function store() {
  busy.value = true
  const ok = await admin.run('Adresse gespeichert', () => props.save({ ...form }))
  busy.value = false
  if (!ok) return
  emit('saved')
  if (props.site.url || form.address) await ask()
}
async function ask() {
  busy.value = true
  const site = await admin.attempt(props.check)
  busy.value = false
  if (site) emit('checked', site)
}
</script>

<template>
  <section class="box">
    <h2>Adresse</h2>
    <p v-if="site.url"><a :href="site.url" target="_blank" rel="noopener">{{ site.url }}</a>{{ ' ' }}<span v-if="site.reachable !== null && site.reachable !== undefined" class="tag" :class="site.reachable ? 'tag-good' : 'tag-bad'">{{ site.reachable ? 'erreichbar' : 'nicht erreichbar' }}</span></p>
    <p v-else class="muted">Noch keine Adresse. Trage hier eine ein oder gib dem Spiel zuerst eine Domain.</p>
    <p v-if="site.problem">{{ site.problem }}</p>
    <p v-if="site.checkedAt" class="muted">Geprüft {{ formatStamp(site.checkedAt) }}. {{ site.linked ? 'Der Link steht im Spiel in der Seitenleiste.' : 'Im Spiel steht zurzeit kein Link.' }}</p>
    <form v-if="admin.can('SYSTEM_SETTINGS')" class="part" @submit.prevent="store">
      <label class="field">Andere Adresse, leer für die Subdomain „{{ site.key }}.“ <input v-model="form.address" class="input" maxlength="200" :placeholder="`https://${site.key}.example.de`" autocomplete="off" /></label>
      <label class="field">Link im Spiel <select v-model="form.shown" class="input"><option value="AUTO">Sobald die Adresse erreichbar ist</option><option value="ON">Immer</option><option value="OFF">Nie</option></select></label>
      <div class="actions"><button class="btn btn-primary" :disabled="busy || !changed">Speichern</button><button type="button" class="btn" :disabled="busy || !site.url" @click="ask">Jetzt prüfen</button></div>
    </form>
    <p v-else class="muted">Die Adresse ändert nur, wer das Recht „Spieleinstellungen ändern“ hat.</p>
  </section>
</template>

<style scoped>
.part { display: grid; gap: 10px; }
</style>
