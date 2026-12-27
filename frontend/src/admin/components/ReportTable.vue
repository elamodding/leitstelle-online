<script setup lang="ts">
import { computed, ref } from 'vue'
import { cellText, download, formatUnit, tableCsv, type Cell, type Column, type ReportTable, type Unit } from '../insights'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'

/** Tabelle einer Auswertung: nach jeder Spalte sortierbar, Spieler und Verbünde führen zu ihrem Eintrag. */
const props = defineProps<{ table: ReportTable }>()
const FIRST = 15
const admin = useAdmin()
const sorted = ref<{ column: number; down: boolean }>()
const all = ref(false)
const WORDS = ['TEXT', 'ORG', 'MONEY', 'PLAYER', 'ALLIANCE']
const isNumber = (column: Column) => !WORDS.includes(column.type) && column.type !== 'STAMP'

function sort(column: number) {
  const words = WORDS.includes(props.table.columns[column]!.type)
  sorted.value = sorted.value?.column === column ? { column, down: !sorted.value.down } : { column, down: !words }
}
const rows = computed(() => {
  const by = sorted.value
  if (!by) return props.table.rows
  const value = (row: Cell[]) => (typeof row[by.column] === 'number' ? row[by.column] as number : cellText(row[by.column]).toLowerCase())
  return [...props.table.rows].sort((a, b) => {
    const [x, y] = [value(a), value(b)]
    // Was fehlt, steht immer am Ende.
    if (x === '' || y === '') return x === y ? 0 : x === '' ? 1 : -1
    const order = typeof x === 'number' && typeof y === 'number' ? x - y : String(x).localeCompare(String(y), 'de')
    return by.down ? -order : order
  })
})
const visible = computed(() => (all.value ? rows.value : rows.value.slice(0, FIRST)))
const pageOf = (type: Column['type']) => (type === 'PLAYER' ? 'spieler' as const : 'verbuende' as const)
const mayOpen = (type: Column['type']) => admin.can(type === 'PLAYER' ? 'PLAYERS_VIEW' : 'ALLIANCES')
const show = (cell: Cell | undefined, column: Column) =>
  cell === null || cell === undefined ? '–' : column.type === 'STAMP' ? formatStamp(String(cell)) : typeof cell === 'number' ? formatUnit(cell, column.type as Unit) : cellText(cell)
const order = (i: number) => (sorted.value?.column === i ? (sorted.value.down ? 'descending' : 'ascending') : undefined)
</script>

<template>
  <section class="box">
    <div>
      <div class="actions">
        <h2>{{ table.title }}</h2>
        <button type="button" class="btn btn-small" :aria-label="`${table.title} als CSV-Datei speichern`" @click="download(table.title, tableCsv(table))">CSV</button>
      </div>
      <p v-if="table.hint" class="muted">{{ table.hint }}</p>
    </div>
    <p v-if="!rows.length" class="empty">In diesem Zeitraum gibt es nichts zu zeigen.</p>
    <template v-else>
      <div class="scroll">
        <table class="table">
          <thead>
            <tr>
              <th v-for="(column, i) in table.columns" :key="column.label" :class="{ num: isNumber(column) }" :aria-sort="order(i)">
                <button type="button" @click="sort(i)">{{ column.label }}<span aria-hidden="true">{{ order(i) ? (sorted!.down ? ' ▾' : ' ▴') : '' }}</span></button>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(row, r) in visible" :key="r">
              <td v-for="(column, i) in table.columns" :key="column.label" :class="{ num: isNumber(column) }">
                <button
                  v-if="(column.type === 'PLAYER' || column.type === 'ALLIANCE') && row[i] && typeof row[i] === 'object' && mayOpen(column.type)"
                  type="button" class="link" @click="admin.go(pageOf(column.type), (row[i] as { id: number }).id)"
                >{{ cellText(row[i]) }}</button>
                <template v-else>{{ show(row[i], column) }}</template>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <button v-if="rows.length > FIRST" type="button" class="btn btn-small more" @click="all = !all">{{ all ? 'Weniger zeigen' : `Alle ${rows.length} zeigen` }}</button>
    </template>
  </section>
</template>

<style scoped>
h2 { margin-right: auto; }
p { margin: 2px 0 0; font-size: 13px; }
th button { padding: 0; background: none; border: 0; color: inherit; font: inherit; text-align: inherit; cursor: pointer; }
th button:hover { color: #fff; }
.more { justify-self: start; }
</style>
