<script setup lang="ts">
import { nextTick, ref, useId, useTemplateRef } from 'vue'
import { prefix, wrap, type Edit } from '@/lib/markup'
import FormattedText from './FormattedText.vue'

/** Textfeld mit Knöpfen für die Formatierungen von Discord und einer Vorschau. */
const text = defineModel<string>({ required: true })
defineProps<{ label: string; rows?: number; maxlength?: number }>()
const field = useTemplateRef<HTMLTextAreaElement>('field')
const preview = ref(false)
const id = useId()

type Tool = { name: string; sign: string; show: string; css?: string } & ({ kind: 'wrap'; sample: string } | { kind: 'prefix' } | { kind: 'link' })
const TOOLS: Tool[] = [
  { kind: 'prefix', name: 'Große Überschrift', sign: '# ', show: 'H1' },
  { kind: 'prefix', name: 'Mittlere Überschrift', sign: '## ', show: 'H2' },
  { kind: 'prefix', name: 'Kleine Überschrift', sign: '### ', show: 'H3' },
  { kind: 'wrap', name: 'Fett', sign: '**', sample: 'fetter Text', show: 'F', css: 'font-weight: 800' },
  { kind: 'wrap', name: 'Kursiv', sign: '*', sample: 'kursiver Text', show: 'K', css: 'font-style: italic' },
  { kind: 'wrap', name: 'Unterstrichen', sign: '__', sample: 'unterstrichener Text', show: 'U', css: 'text-decoration: underline' },
  { kind: 'wrap', name: 'Durchgestrichen', sign: '~~', sample: 'durchgestrichener Text', show: 'S', css: 'text-decoration: line-through' },
  { kind: 'prefix', name: 'Liste', sign: '- ', show: '• Liste' },
  { kind: 'prefix', name: 'Nummerierte Liste', sign: '1. ', show: '1. Liste' },
  { kind: 'prefix', name: 'Zitat', sign: '> ', show: '❙ Zitat' },
  { kind: 'wrap', name: 'Code', sign: '`', sample: 'Code', show: '</>' },
  { kind: 'wrap', name: 'Verdeckt, erst nach einem Klick zu lesen', sign: '||', sample: 'verdeckter Text', show: 'Spoiler' },
  { kind: 'link', name: 'Link mit eigenem Text', sign: '', show: 'Link' },
]
function edit(tool: Tool) {
  const el = field.value
  if (!el) return
  const [value, start, end] = [el.value, el.selectionStart, el.selectionEnd]
  let change: Edit
  if (tool.kind === 'link') {
    const label = value.slice(start, end) || 'Text'
    const added = `[${label}](https://)`
    change = { from: start, to: end, text: added, start: start + added.length - 1, end: start + added.length - 1 }
  } else change = tool.kind === 'wrap' ? wrap(value, start, end, tool.sign, tool.sample) : prefix(value, start, end, tool.sign)
  if (el.maxLength >= 0 && value.length - (change.to - change.from) + change.text.length > el.maxLength) return
  el.focus()
  el.setSelectionRange(change.from, change.to)
  // So bleibt „Rückgängig“ möglich. Wo der Browser das nicht kennt, wird der Text direkt gesetzt.
  if (!document.execCommand('insertText', false, change.text)) el.setRangeText(change.text, change.from, change.to)
  text.value = el.value
  void nextTick(() => el.setSelectionRange(change.start, change.end))
}
const KEYS: Record<string, string> = { b: '**', i: '*', u: '__' }
function shortcut(event: KeyboardEvent) {
  const sign = (event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey ? KEYS[event.key.toLowerCase()] : undefined
  if (!sign) return
  event.preventDefault()
  edit(TOOLS.find((t) => t.sign === sign)!)
}
</script>

<template>
  <div class="field format">
    <div class="head">
      <label :for="id">{{ label }}</label>
      <div class="view" role="group" aria-label="Ansicht">
        <button type="button" :aria-pressed="!preview" @click="preview = false">Schreiben</button>
        <button type="button" :aria-pressed="preview" @click="preview = true">Vorschau</button>
      </div>
    </div>
    <div v-show="!preview" class="tools" role="group" aria-label="Formatierung">
      <button v-for="tool in TOOLS" :key="tool.name" type="button" :title="tool.name" :aria-label="tool.name" @mousedown.prevent @click="edit(tool)"><span :style="tool.css">{{ tool.show }}</span></button>
    </div>
    <textarea v-show="!preview" :id="id" ref="field" v-model="text" class="input" :rows="rows ?? 10" :maxlength="maxlength" @keydown="shortcut" />
    <div v-if="preview" class="shown"><FormattedText v-if="text.trim()" :text="text" /><p v-else class="muted">Noch steht hier nichts.</p></div>
    <small class="muted">Wie auf Discord: # Überschrift, **fett**, *kursiv*, - Liste, &gt; Zitat<template v-if="maxlength"> · {{ text.length }} von {{ maxlength }} Zeichen</template></small>
  </div>
</template>

<style scoped>
.format { display: grid; gap: 5px; min-width: 0; }
.head { display: flex; align-items: end; justify-content: space-between; gap: 10px; }
.view, .tools { display: flex; flex-wrap: wrap; gap: 3px; }
button { min-width: 30px; height: 28px; padding: 0 8px; background: var(--surface-3); border: 1px solid var(--line); border-radius: var(--radius); color: var(--text); font-size: 13px; }
button:hover { border-color: var(--border); color: #fff; }
.view [aria-pressed='true'] { border-color: var(--brand-red); color: #fff; }
textarea { width: 100%; resize: vertical; }
.shown { min-height: 160px; max-height: 420px; overflow: auto; padding: 12px 14px; background: var(--surface-1); border: 1px solid var(--line); border-radius: var(--radius); }
@media (pointer: coarse) { button { min-width: 38px; height: 36px; } }
</style>
