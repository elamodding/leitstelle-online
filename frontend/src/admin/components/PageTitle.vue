<script setup lang="ts">
import { computed } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import { GROUPS } from '../pages'
import { useAdmin } from '../store'

/** Kopf jeder Seite: Zeichen, Bereich, Name und in einem Satz, wofür sie da ist. Mit `title` die Akte oder das Formular dahinter, der Weg zurück steht darüber, `back` ist der Reiter dort. */
defineProps<{ title?: string; online?: boolean; back?: string }>()
const admin = useAdmin()
const group = computed(() => GROUPS.find((g) => g.pages.some((p) => p.key === admin.page)))
const page = computed(() => group.value?.pages.find((p) => p.key === admin.page))
</script>

<template>
  <div v-if="page" class="page-title">
    <span class="sign"><UiIcon :name="page.icon" :size="22" /></span>
    <div>
      <p class="path">
        <a v-if="title" :href="`/admin/${page.key}${back ? `/${back}` : ''}`" @click.exact.prevent="admin.go(page.key, back)"><UiIcon name="left" :size="12" /> {{ page.label }}</a>
        <template v-else>{{ group!.label }}</template>
      </p>
      <h1 :class="{ online }" :title="online ? 'Gerade online' : undefined">{{ title ?? page.label }}</h1>
      <p v-if="!title" class="about">{{ page.about }}</p>
    </div>
  </div>
</template>

<style scoped>
.page-title { flex: 1 1 320px; display: flex; align-items: center; gap: 12px; min-width: 0; margin-right: auto; }
.page-title > div { min-width: 0; }
.sign { flex: none; display: grid; place-items: center; width: 46px; height: 46px; border-radius: var(--radius); background: var(--brand-red); color: #fff; }
.path { color: var(--text-muted); font-size: 12px; line-height: 1.3; }
.path a { display: inline-flex; align-items: center; gap: 4px; margin: 0 0 3px; padding: 2px 9px 2px 5px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-3); color: var(--text) !important; font-size: 13px; text-decoration: none; }
.path a:hover { background: var(--hover); color: #fff !important; }
@media (pointer: coarse) { .path a { padding: 7px 12px 7px 8px; } }
h1 { line-height: 1.15; overflow-wrap: anywhere; }
.about { max-width: 78ch; color: var(--text-muted); font-size: 14px; }
@media (max-width: 800px) { .sign { display: none; } }
</style>
