<script setup lang="ts">
import { computed } from 'vue'
import { byArea } from '../staff'
import { useAdmin } from '../store'

/** Alle Teamränge als Auswahl, nach Bereichen gruppiert. */
const admin = useAdmin()
const areas = computed(() => byArea(admin.roles))
</script>

<template>
  <optgroup v-for="a in areas" :key="a.name" :label="a.name">
    <option v-for="r in a.ranks" :key="r.role" :value="r.role">{{ r.name }}</option>
  </optgroup>
</template>
