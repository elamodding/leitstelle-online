<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import FormattedText from '@/components/FormattedText.vue'
import VehicleDrawing from '@/components/VehicleDrawing.vue'
import { formatNumber } from '@/lib/format'
import { orgIcon } from '@/lib/icons'
import type { VehicleType } from '@/lib/types'
import PageProblem from '@/site/PageProblem.vue'
import type { Block, Page } from './types'
import { info, title, useLoad, wikiGet } from './wiki'

/** So viele Zeilen stehen sofort da. Eine Feuerwache kennt über hundert Fahrzeuge. */
const FIRST = 30
const props = defineProps<{ section: string; name: string }>()
const { data, problem, reload } = useLoad(() => [props.section, props.name], () => wikiGet<Page>(`/${props.section}/${encodeURIComponent(props.name)}`))
const opened = ref(new Set<string>())
watch(data, (d) => { opened.value = new Set(); if (d) title(d.name ? `${d.title}: ${d.name}` : d.title) })
const place = computed(() => info.value?.sections.find((s) => s.key === props.section)?.title ?? '')
const vehicle = computed(() => data.value?.drawing && ({ icon: data.value.drawing.icon, org: data.value.drawing.org, capabilities: { water: data.value.drawing.water } } as unknown as VehicleType))
const shown = (b: Block) => (opened.value.has(b.title) ? b.items : b.items.slice(0, FIRST))
/** Kurze Zeilen passen nebeneinander, Texte und Beispiele nicht. */
const wide = (b: Block) => b.items.some((i) => i.links.length || (i.note?.length ?? 0) > 60)
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <article v-else-if="data">
    <p class="crumbs"><a href="/">Wiki</a> › <a :href="`/${data.section}`">{{ place }}</a><template v-if="data.group"> › {{ data.group }}</template></p>
    <header>
      <!-- eslint-disable-next-line vue/no-v-html -->
      <i v-if="data.org" :class="`org-${data.org}`" v-html="orgIcon(data.org, 24)" />
      <div><h1>{{ data.title }}</h1><p v-if="data.name" class="muted">{{ data.name }}</p></div>
    </header>
    <div class="top">
      <FormattedText v-if="data.text" class="text" :text="data.text" />
      <VehicleDrawing v-if="vehicle && data.drawing" class="drawing" :type="vehicle" :max-water="data.drawing.maxWater" :height="130" />
      <dl v-if="data.facts.length" class="sheet facts"><div v-for="f in data.facts" :key="f.label"><dt>{{ f.label }}</dt><dd><a v-if="f.path" :href="f.path">{{ f.value }}</a><template v-else>{{ f.value }}</template></dd></div></dl>
    </div>
    <section v-for="(n, i) in data.notes" :key="`n${i}`" class="sheet note"><h2>{{ n.title }}</h2><FormattedText :text="n.text" /></section>
    <section v-for="(b, i) in data.blocks" :key="i">
      <h2>{{ b.title }}</h2>
      <p v-if="b.text" class="muted">{{ b.text }}</p>
      <ul :class="{ wide: wide(b) }">
        <li v-for="(item, k) in shown(b)" :key="k">
          <a v-if="item.path" class="what" :href="item.path">{{ item.text }}</a><b v-else class="what">{{ item.text }}</b>
          <span v-if="item.links.length" class="links"><a v-for="l in item.links" :key="l.path" :href="l.path">{{ l.text }}</a></span>
          <small v-if="item.note" class="muted">{{ item.note }}</small>
        </li>
      </ul>
      <button v-if="shown(b).length < b.items.length" class="btn btn-small" @click="opened = new Set([...opened, b.title])">Alle {{ formatNumber(b.items.length) }} zeigen</button>
      <a v-if="b.more" class="link" :href="b.more.path">{{ b.more.text }}</a>
    </section>
  </article>
</template>

<style scoped>
header { display: flex; align-items: center; gap: 12px; margin-bottom: 16px; }
header i { display: grid; flex: none; place-items: center; width: 44px; height: 44px; background: var(--org); border-radius: var(--radius); color: #fff; }
h1 { font-size: 32px; line-height: 1.1; }
h2 { margin: 26px 0 8px; font-size: 22px; }
a { color: inherit; }
.text { max-width: 720px; font-size: 16px; }
.drawing { display: block; width: 280px; max-width: 100%; margin: 4px 0 12px; }
.facts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(230px, 40%), 1fr)); gap: 12px 20px; margin: 14px 0 0; padding: 14px 16px; }
dt { color: var(--text-muted); font-size: 13px; }
dd { margin: 0; font-weight: 600; }
.note { margin-top: 18px; padding: 12px 16px; border-left: 4px solid var(--brand-red); }
.note h2 { margin: 0 0 6px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 0 24px; margin: 6px 0 8px; padding: 0; list-style: none; }
ul.wide { grid-template-columns: 1fr; }
li { padding: 7px 0; border-bottom: 1px solid var(--line); }
.what { font-weight: 600; }
li small { display: block; font-size: 13px; }
.links { display: flex; flex-wrap: wrap; gap: 5px; margin-top: 5px; }
.links a { padding: 1px 8px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); font-size: 14px; text-decoration: none; }
.links a:hover, a:hover { border-color: var(--brand-red); color: #fff; }
section > .link { margin-left: 10px; }
section > .link:first-of-type { margin-left: 0; }
</style>
