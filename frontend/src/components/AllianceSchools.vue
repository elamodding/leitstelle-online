<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isOpen, schoolTitle } from '@/lib/courses'
import { formatNumber } from '@/lib/format'
import type { School } from '@/lib/types'
import { useStaff } from '@/staff'
import CourseSection from './CourseSection.vue'

/** Schulen anderer Mitglieder: freigegebene Lehrsäle und offene Lehrgänge. */
const game = useGame()
const { members, loaded, reload } = useStaff()
const schools = ref<School[]>([])
const opened = ref<number>()
let request = 0
async function load() {
  const current = ++request
  const result = await game.attempt(() => api.allianceSchools())
  if (result && current === request) schools.value = result
}
watch(() => game.schoolsVersion, load, { immediate: true })

const title = (school: School) => {
  const type = game.buildingType.get(school.typeId)
  return type && schoolTitle(type, school.extensions, game.buildingTypes)
}
const rows = computed(() => schools.value.map((school) => ({
  school,
  type: title(school),
  open: school.courses.filter((c) => c.shared && isOpen(c, game.now)).length,
})))
function changed() {
  void load()
  void reload()
}
</script>

<template>
  <h3>Schulen der Mitglieder</h3>
  <p v-if="!rows.length" class="muted">Gerade hat niemand Lehrsäle für den Verbund freigegeben. In deiner eigenen Schule geht das ganz unten bei „Lehrgänge“.</p>
  <section v-for="{ school, type, open } in rows" :key="school.id" class="card">
    <div class="row">
      <span><strong>{{ school.name }}</strong> <span class="muted">{{ type }}<template v-if="school.place">, {{ school.place }}</template> · von {{ school.owner }}</span></span>
      <span class="muted push">
        <template v-if="school.sharedRooms">{{ school.sharedRooms }} {{ school.sharedRooms === 1 ? 'Lehrsaal' : 'Lehrsäle' }} für euch, {{ school.courseFee ? `Gebühr ${formatNumber(school.courseFee)} Credits` : 'ohne Gebühr' }}</template>
        <template v-if="open"> · {{ open }} {{ open === 1 ? 'offener Lehrgang' : 'offene Lehrgänge' }}</template>
      </span>
      <button class="btn btn-small" :aria-expanded="opened === school.id" :aria-label="`${school.name}: Lehrgänge`" @click="opened = opened === school.id ? undefined : school.id">Lehrgänge</button>
    </div>
    <CourseSection v-if="opened === school.id" :school="school" :members="members" :loaded="loaded" @changed="changed" />
  </section>
</template>

<style scoped>
.card { margin-bottom: 8px; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; }
.push { margin-left: auto; }
</style>
