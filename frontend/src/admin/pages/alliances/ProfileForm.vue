<script setup lang="ts">
import { computed, reactive, watch } from 'vue'
import { adminApi, type AllianceProfile } from '../../api'
import { useAdmin } from '../../store'
import type { AllianceDetail } from '../../types'

const props = defineProps<{ alliance: AllianceDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()

const stored = computed<AllianceProfile>(() => ({
  name: props.alliance.name, tag: props.alliance.tag, description: props.alliance.description ?? '',
  rules: props.alliance.rules ?? '', notice: props.alliance.notice ?? '',
}))
const form = reactive({ ...stored.value })
// Nur bei geänderten Serverwerten übernehmen, sonst gingen Eingaben bei jedem Neuladen verloren.
watch(() => JSON.stringify(stored.value), () => Object.assign(form, stored.value))

async function save() {
  if (await admin.run('Verbund gespeichert.', () => adminApi.saveAlliance(props.alliance.id, { ...form }))) emit('changed')
}
</script>

<template>
  <form class="box" @submit.prevent="save">
    <h2>Profil</h2>
    <label class="field">Name <input v-model="form.name" class="input" required minlength="3" maxlength="40" /></label>
    <label class="field">Kürzel <input v-model="form.tag" class="input" required minlength="2" maxlength="6" /></label>
    <label class="field">Beschreibung <textarea v-model="form.description" class="input" maxlength="1000" /></label>
    <label class="field">Regeln <textarea v-model="form.rules" class="input" maxlength="4000" rows="6" /></label>
    <label class="field">Aushang <textarea v-model="form.notice" class="input" maxlength="500" /></label>
    <div class="actions"><button class="btn btn-primary">Speichern</button></div>
  </form>
</template>
