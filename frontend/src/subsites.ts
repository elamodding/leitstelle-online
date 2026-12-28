import { ref } from 'vue'
import { request } from './lib/api'

/** Weitere Websites des Spiels mit eigener Adresse, Forum, Wiki und News. Der Server nennt nur, was gerade erreichbar ist. */
export const subsites = ref<{ forum?: string; wiki?: string; news?: string; donation?: string }>({})

const load = async () => { subsites.value = await request<typeof subsites.value>('GET', '/api/v1/site/links').catch(() => subsites.value) }
let started = false
/** Nach einem Neustart prüft der Server die Adressen erst bei der ersten Frage, darum bald noch einmal. */
export function loadSubsites() {
  if (started) return
  started = true
  void load()
  setTimeout(() => void load(), 20_000)
  setInterval(() => document.hidden || void load(), 15 * 60_000)
}
