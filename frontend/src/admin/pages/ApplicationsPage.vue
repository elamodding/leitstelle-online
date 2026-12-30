<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { APPLICATION_STATE, undecided } from '@/lib/application'
import { formatDate } from '@/lib/format'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { ApplicationOverview, TeamApplication } from '../types'
import ApplicationDetail from './applications/ApplicationDetail.vue'
import ApplicationSettings from './applications/ApplicationSettings.vue'

const REFRESH_MS = 30_000
const admin = useAdmin()
const { tabs, tab, rest, open } = useTab('bewerbungen')
const data = ref<ApplicationOverview>()
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  data.value = await admin.attempt(adminApi.applications) ?? data.value
}
onMounted(() => {
  void load()
  // Während jemand liest oder schreibt, soll sich nichts unter den Fingern ändern.
  timer = setInterval(() => document.hidden || rest.value || tab.value === 'formular' || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))
watch(rest, (now) => now || void load())

const selected = computed(() => data.value?.applications.find((a) => String(a.id) === rest.value))
const waiting = computed(() => data.value?.applications.filter((a) => undecided(a.state)) ?? [])
const decided = computed(() => data.value?.applications.filter((a) => !undecided(a.state)) ?? [])
const show = (a: TeamApplication) => admin.go('bewerbungen', `eingegangen/${a.id}`)
const address = `${location.origin}/?bewerben`
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="tabs" :tab="tab" :counts="{ eingegangen: data?.applications.filter((a) => a.state === 'NEW').length }" @open="(key) => open(key as typeof tab)" />
    <template v-if="data">
      <ApplicationSettings v-if="tab === 'formular'" :form="data.form" @saved="load" />
      <template v-else-if="rest">
        <ApplicationDetail v-if="selected" :key="selected.id" :application="selected" @changed="load" />
        <EmptyNote v-else icon="star" title="Diese Bewerbung gibt es nicht mehr">Sie wurde zurückgezogen oder gelöscht.<template #action><button class="btn" @click="admin.go('bewerbungen')">Zu allen Bewerbungen</button></template></EmptyNote>
      </template>
      <template v-else>
        <p v-if="!data.form.open || !data.form.posts.some((p) => p.open)" class="alert" role="alert">Zurzeit kann sich niemand bewerben: {{ data.form.open ? 'Kein Posten ist als gesucht markiert.' : 'Bewerbungen sind abgeschaltet.' }} Ändern kannst du das unter „Formular“.</p>
        <HelpNote>Spieler bewerben sich im Spiel unter „Hilfe“ → „Ins Team“. Mit dem Link <b>{{ address }}</b> kommen sie direkt zum Formular, zum Beispiel von Discord aus. Deine Entscheidung landet im Postfach des Spielers. {{ data.keepDays }} Tage danach löscht das Spiel die Bewerbung. Einen Teamrang bekommt niemand von selbst, den vergibt nur der Owner.</HelpNote>
        <template v-for="group in [{ title: 'Offen', list: waiting }, { title: 'Entschieden', list: decided }]" :key="group.title">
          <template v-if="group.list.length">
            <h2>{{ group.title }}</h2>
            <div class="scroll">
              <table class="table">
                <thead><tr><th>Spieler</th><th>Posten</th><th>Stand</th><th>Eingegangen</th><th /></tr></thead>
                <tbody>
                  <tr v-for="a in group.list" :key="a.id">
                    <td><button type="button" class="link" @click="show(a)">{{ a.name }}</button></td>
                    <td>{{ a.post }}</td>
                    <td><span class="tag" :class="{ 'tag-bad': a.state === 'NEW', 'tag-good': a.state === 'ACCEPTED' }">{{ a.state === 'NEW' ? 'Neu' : APPLICATION_STATE[a.state] }}</span></td>
                    <td>{{ formatDate(a.createdAt) }}</td>
                    <td><button class="btn btn-small" :aria-label="`Bewerbung von ${a.name} öffnen`" @click="show(a)">Öffnen</button></td>
                  </tr>
                </tbody>
              </table>
            </div>
          </template>
        </template>
        <EmptyNote v-if="!data.applications.length" icon="star" title="Noch keine Bewerbungen">Sobald sich jemand bewirbt, steht die Bewerbung hier, und das Team bekommt einen Hinweis.</EmptyNote>
      </template>
    </template>
  </section>
</template>
