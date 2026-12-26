<script lang="ts">
import { defineComponent, h, type VNodeChild } from 'vue'
import { parseMarkup, type Block, type Inline } from '@/lib/markup'

/** Zeigt Text mit Formatierungen wie auf Discord. */
const inline = (parts: Inline[]): VNodeChild[] => parts.map((part) => {
  if (typeof part === 'string') return part
  if (part.tag === 'code') return h('code', part.text)
  if (part.tag === 'a') return [h('a', { href: part.href, target: '_blank', rel: 'noopener noreferrer nofollow' }, inline(part.inner)), part.host && h('small', { class: 'host' }, ` (${part.host})`)]
  if (part.tag === 'spoiler') {
    const open = (event: Event) => (event.currentTarget as HTMLElement).classList.toggle('open')
    return h('span', { class: 'spoiler', role: 'button', tabindex: 0, title: 'Verdeckt, zum Zeigen klicken', onClick: open, onKeydown: (event: KeyboardEvent) => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); open(event) } } }, inline(part.inner))
  }
  return h(part.tag, inline(part.inner))
})
const block = (b: Block): VNodeChild => {
  switch (b.tag) {
    case 'gap': return h('div', { class: 'gap' })
    case 'pre': return h('pre', b.text)
    case 'quote': return h('blockquote', b.blocks.map(block))
    case 'list': return h('ul', b.items.map((item) => h('li', { style: { marginLeft: `${item.depth * 20}px` } }, [h('span', { class: 'mark' }, item.mark === undefined ? '•' : `${item.mark}.`), h('span', inline(item.inner))])))
    // Die Seite hat schon eigene Überschriften, diese liegen darunter.
    case 'h1': case 'h2': case 'h3': return h(`h${Number(b.tag[1]) + 3}`, { class: b.tag }, inline(b.inner))
    case 'small': return h('p', { class: 'small' }, inline(b.inner))
    default: return h('p', inline(b.inner))
  }
}
export default defineComponent({
  props: { text: { type: String, required: true } },
  setup: (props) => () => h('div', { class: 'formatted' }, parseMarkup(props.text).map(block)),
})
</script>

<style>
.formatted { line-height: 1.5; overflow-wrap: anywhere; }
.formatted p { margin: 0; white-space: pre-wrap; }
.formatted .gap { height: 0.7em; }
.formatted h4, .formatted h5, .formatted h6 { margin: 0.45em 0 0.2em; color: #fff; font-family: var(--font-head); font-weight: 700; line-height: 1.2; }
.formatted > :first-child { margin-top: 0; }
.formatted .h1 { font-size: 26px; }
.formatted .h2 { font-size: 22px; }
.formatted .h3 { font-size: 18px; }
.formatted .small, .formatted .host { color: var(--text-muted); font-size: 13px; }
.formatted ul { margin: 2px 0; padding: 0; list-style: none; }
.formatted li { display: grid; grid-template-columns: minmax(18px, auto) minmax(0, 1fr); gap: 4px; }
.formatted .mark { color: var(--text-muted); font-variant-numeric: tabular-nums; }
.formatted blockquote { margin: 4px 0; padding: 2px 0 2px 12px; border-left: 4px solid var(--border); }
.formatted code, .formatted pre { background: #0b0b0b; border: 1px solid var(--line); border-radius: var(--radius); font-family: ui-monospace, monospace; font-size: 0.9em; }
.formatted code { padding: 1px 4px; }
.formatted pre { margin: 4px 0; padding: 8px 10px; white-space: pre-wrap; }
.formatted a { color: inherit; text-decoration: underline; text-decoration-color: var(--brand-red); text-underline-offset: 3px; }
.formatted .spoiler { border-radius: 3px; background: #4a4d51; color: transparent; cursor: pointer; }
.formatted .spoiler:not(.open) * { visibility: hidden; }
.formatted .spoiler.open { background: var(--surface-3); color: inherit; }
</style>
