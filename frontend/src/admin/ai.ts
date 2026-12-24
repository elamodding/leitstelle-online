/** Anbieter mit OpenAI-kompatibler Schnittstelle, die der Adminbereich vorschlägt. */
export interface AiProvider {
  key: string
  name: string
  url: string
  /** Hier gibt es den Schlüssel. */
  keys?: string
  cost: string
  /** Bevorzugte Modelle, das erste passende wird vorgewählt. */
  prefer: RegExp[]
}

export const AI_PROVIDERS: AiProvider[] = [
  {
    key: 'gemini', name: 'Google Gemini', url: 'https://generativelanguage.googleapis.com/v1beta/openai',
    keys: 'https://aistudio.google.com/apikey',
    cost: 'Google verlangt für Angebote an Nutzer in der EU ein Projekt mit hinterlegter Zahlungsart, das Gratis-Kontingent allein ist dafür nicht erlaubt. '
      + 'Die Texte sind kurz und die Bewertungen je Tag begrenzt, mit einem Flash-Lite-Modell bleibt der Verbrauch klein. Lege bei Google zusätzlich ein Budget fest.',
    prefer: [/^gemini-flash-lite-latest$/, /^gemini-[\d.]+-flash-lite$/, /^gemini-flash-latest$/, /^gemini-[\d.]+-flash$/],
  },
  {
    key: 'mistral', name: 'Mistral (Frankreich)', url: 'https://api.mistral.ai/v1', keys: 'https://console.mistral.ai/api-keys',
    cost: 'Anbieter aus der EU. Ob dein Konto kostenlose Anfragen enthält, steht dort unter den Nutzungsgrenzen, sonst zahlst du nach Verbrauch. '
      + 'Prüfe in den Einstellungen auch, ob deine Texte zum Training verwendet werden.',
    prefer: [/^mistral-small-latest$/, /^mistral-small/],
  },
  {
    key: 'groq', name: 'Groq', url: 'https://api.groq.com/openai/v1', keys: 'https://console.groq.com/keys',
    cost: 'Groq mit q, nicht das kostenpflichtige „Grok“ von xAI. Es gibt einen Gratis-Tarif mit einer Grenze je Tag, ohne hinterlegte Zahlungsdaten entstehen keine Kosten.',
    prefer: [/^openai\/gpt-oss-120b$/, /gpt-oss/],
  },
  {
    key: 'ollama', name: 'Eigene KI auf dem Server (Ollama)', url: 'http://127.0.0.1:11434/v1',
    cost: 'Kostet nichts und schickt keine Texte nach außen, braucht aber einige GB freien Arbeitsspeicher. Installiere Ollama vorher selbst und lade ein Modell. '
      + 'Einen echten Schlüssel gibt es nicht, trage zum Beispiel „ollama-lokal“ ein. Antwortet das Modell nicht in 20 Sekunden, bewerten feste Regeln.',
    prefer: [/gemma/, /mistral/, /llama/],
  },
]

export const OTHER = 'andere'

export const providerOf = (url: string) => AI_PROVIDERS.find((p) => p.url === url.trim().replace(/\/+$/, ''))

export function preferredModel(url: string, models: string[]): string {
  for (const wish of providerOf(url)?.prefer ?? []) {
    const hit = models.filter((m) => wish.test(m)).sort((a, b) => b.localeCompare(a, 'en', { numeric: true }))[0]
    if (hit) return hit
  }
  return ''
}
