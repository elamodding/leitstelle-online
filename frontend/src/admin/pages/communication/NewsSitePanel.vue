<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import AddressBox from '../../components/AddressBox.vue'
import { useAdmin } from '../../store'
import type { NewsSiteState } from '../../types'

const admin = useAdmin()
const state = ref<NewsSiteState>()
const busy = ref(false)

async function load() { state.value = await admin.attempt(adminApi.newsSite) ?? state.value }
onMounted(load)
async function toggle() {
  if (!state.value) return
  const open = !state.value.open
  busy.value = true
  await admin.run(open ? 'News-Website geöffnet' : 'News-Website geschlossen', () => adminApi.newsSiteOptions({ open }))
  busy.value = false
  await load()
}
</script>

<template>
  <details v-if="state" class="box">
    <summary>News-Website <span class="tag" :class="state.open ? 'tag-good' : 'tag-bad'">{{ state.open ? 'geöffnet' : 'geschlossen' }}</span> <span v-if="state.site.url" class="muted">{{ state.site.url }}</span></summary>
    <div class="boxes">
      <AddressBox :site="state.site" :save="adminApi.newsSiteAddress" :check="adminApi.checkNewsSite" @saved="load" @checked="state.site = $event" />
      <section class="box">
        <h2>Inhalt</h2>
        <p>Jedes Update steht mit seinem Changelog von selbst dort, ebenso laufende und vergangene Events. Ob ein kommendes Event schon angekündigt wird, stellst du beim Event ein. Deine Artikel schreibst du hier darunter.</p>
        <div v-if="admin.can('COMMUNICATION_NEWS')" class="actions"><button class="btn" :disabled="busy" @click="toggle">{{ state.open ? 'Website schließen' : 'Website öffnen' }}</button></div>
      </section>
    </div>
  </details>
</template>

<style scoped>
summary { cursor: pointer; font-weight: 600; }
.boxes { margin-top: 12px; }
</style>
