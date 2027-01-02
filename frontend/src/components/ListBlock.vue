<script setup lang="ts">
import { useTemplateRef } from 'vue'
import { useNear } from '@/lib/near'

/**
 * Ein Stück einer langen Liste. Der Browser schaut bei jedem Bild nach, welche Teile in der Nähe sind, das kostet bei Hunderten
 * einzelnen Einträgen so viel wie die Karte selbst. Bei wenigen großen Stücken merkt man nichts davon.
 */
defineProps<{ height: number }>()
const near = useNear(useTemplateRef<HTMLElement>('block'))
</script>

<template>
  <div ref="block" class="block" :style="{ containIntrinsicHeight: `auto ${height}px` }"><slot :near="near" /></div>
</template>

<style scoped>
/* Was gerade nicht zu sehen ist, muss der Browser auch nicht berechnen. */
.block { content-visibility: auto; }
</style>
