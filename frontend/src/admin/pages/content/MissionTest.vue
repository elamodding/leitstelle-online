<script setup lang="ts">
import { ref } from 'vue'
import { adminApi } from '../../api'
import AdminMap from '../../components/AdminMap.vue'
import { useAdmin } from '../../store'
import type { MissionContent, Position } from '../../types'

const props = defineProps<{ mission: MissionContent }>()
const admin = useAdmin()
const own = ref(false)
const point = ref<Position>()

async function run() {
  // Neue Vorlagen haben oft noch keinen gültigen Schlüssel, für den Test genügt ein Platzhalter.
  const key = /^[a-z0-9-]+$/.test(props.mission.key ?? '') ? props.mission.key : 'testlauf'
  await admin.run('Testeinsatz für dich erzeugt.', () =>
    adminApi.testMission({ ...props.mission, key }, own.value ? point.value : undefined))
}
</script>

<template>
  <div class="box">
    <h2>Testlauf</h2>
    <p class="muted">Erzeugt den Einsatz mit dem jetzigen Stand nur für dich im Spiel, ohne zu speichern.</p>
    <label class="check"><input v-model="own" type="checkbox" /> Ort selbst wählen (sonst nahe einer eigenen Wache)</label>
    <AdminMap v-if="own" v-model="point" />
    <div class="actions"><button type="button" class="btn" :disabled="own && !point" @click="run">Testlauf</button></div>
  </div>
</template>
