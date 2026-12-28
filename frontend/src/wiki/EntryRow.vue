<script setup lang="ts">
import { computed } from 'vue'
import { orgIcon } from '@/lib/icons'
import { ORG_NAMES } from '@/lib/orgs'
import type { Entry, Listing } from './types'
import { show } from './wiki'

const props = defineProps<{ entry: Entry; columns: Listing['columns'] }>()
const org = computed(() => (props.entry.org && props.entry.org in ORG_NAMES ? ORG_NAMES[props.entry.org as keyof typeof ORG_NAMES] : ''))
</script>

<template>
  <tr>
    <td><a :href="entry.path" class="plain name"><!-- eslint-disable-next-line vue/no-v-html --><i v-if="entry.org" :class="`org-${entry.org}`" :title="org" v-html="orgIcon(entry.org, 16)" /><span><b>{{ entry.title }}</b><small v-if="entry.name" class="muted">{{ entry.name }}</small></span></a></td>
    <td v-for="(c, i) in columns" :key="c.label" class="num">{{ show(entry.values[i]!, c.unit) }}</td>
  </tr>
</template>

<style scoped>
.name { display: flex; align-items: center; gap: 10px; }
.name b { font-weight: 600; }
.name small { display: block; }
i { display: grid; flex: none; place-items: center; width: 26px; height: 26px; background: var(--org); border-radius: var(--radius); color: #fff; }
</style>
