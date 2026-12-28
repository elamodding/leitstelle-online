/** So schnell antwortet niemand. */
const TOO_FAST_MS = 60

/**
 * Rückfrage vor dem Schließen. Manche Browser zeigen keine Rückfragen, etwa der in TikTok, Instagram oder Discord eingebaute, und
 * antworten sofort mit nein. Dann ließe sich das Fenster nie mehr schließen, also gilt das als ja.
 */
export function confirmLeave(text: string): boolean {
  const start = performance.now()
  return window.confirm(text) || performance.now() - start < TOO_FAST_MS
}
