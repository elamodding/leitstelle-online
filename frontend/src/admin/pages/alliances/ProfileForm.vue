<script setup lang="ts">
import { computed, reactive, watch } from 'vue'
import AlliancePictures from '@/components/AlliancePictures.vue'
import FormatField from '@/components/FormatField.vue'
import type { AllianceImageKind } from '@/lib/types'
import { adminApi, type AllianceProfile } from '../../api'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import type { AllianceDetail } from '../../types'
import { useUnsaved } from '../../unsaved'

const props = defineProps<{ alliance: AllianceDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()

const stored = computed<AllianceProfile>(() => ({
  name: props.alliance.name, tag: props.alliance.tag, description: props.alliance.description ?? '',
  rules: props.alliance.rules ?? '', notice: props.alliance.notice ?? '', color: props.alliance.color, motto: props.alliance.motto,
  welcome: props.alliance.welcome, applications: props.alliance.applications,
}))
const form = reactive({ ...stored.value })
// Nur bei geänderten Serverwerten übernehmen, sonst gingen Eingaben bei jedem Neuladen verloren.
watch(() => JSON.stringify(stored.value), () => Object.assign(form, stored.value))
/** Leere Felder und fehlende Werte sind dasselbe. */
const filled = (profile: AllianceProfile) => JSON.stringify(Object.entries(profile).map(([key, value]) => [key, value || null]))
useUnsaved(() => filled(form) !== filled(stored.value), String(props.alliance.id))

async function save() {
  if (await admin.run('Verbund gespeichert.', () => adminApi.saveAlliance(props.alliance.id, { ...form }))) emit('changed')
}
async function picture(text: string, action: () => Promise<unknown>) {
  if (await admin.run(text, action)) emit('changed')
}
const upload = (kind: AllianceImageKind, file: File) => picture('Bild gespeichert.', () => adminApi.uploadAllianceImage(props.alliance.id, kind, file))
const drop = (kind: AllianceImageKind) => picture('Bild entfernt.', () => adminApi.removeAllianceImage(props.alliance.id, kind))
</script>

<template>
  <div class="box">
    <h2>Profil</h2>
    <RightBox right="ALLIANCES_EDIT">
    <AlliancePictures :logo="alliance.logo" :banner="alliance.banner" @upload="upload" @remove="drop" @fail="admin.notify($event, 'error')" />
    <form class="fields" @submit.prevent="save">
      <label class="field">Name <input v-model="form.name" class="input" required minlength="3" maxlength="40" /></label>
      <label class="field">Kürzel <input v-model="form.tag" class="input" required minlength="2" maxlength="6" /></label>
      <label class="field">Motto <input v-model="form.motto" class="input" maxlength="80" /></label>
      <label class="field">Farbe <input v-model="form.color" class="color" type="color" /></label>
      <label class="field">Beschreibung <textarea v-model="form.description" class="input" maxlength="1000" /></label>
      <FormatField v-model="form.rules" label="Regeln" :maxlength="4000" />
      <label class="field">Aushang <textarea v-model="form.notice" class="input" maxlength="500" /></label>
      <label class="field">Begrüßung, geht neuen Mitgliedern ins Postfach <textarea v-model="form.welcome" class="input" maxlength="1000" /></label>
      <label><input v-model="form.applications" type="checkbox" /> Spieler können sich bewerben</label>
      <div class="actions"><button class="btn btn-primary">Speichern</button></div>
    </form>
    </RightBox>
  </div>
</template>

<style scoped>
.fields { display: contents; }
.color { width: 64px; height: 32px; padding: 2px; }
</style>
