/** Kleine Vorlieben auf diesem Gerät. Ohne Speicher (privates Fenster) gilt einfach die Vorgabe. */
export function readStored(key: string, fallback: string): string {
  try {
    return localStorage.getItem(key) ?? fallback
  } catch {
    return fallback
  }
}
export function store(key: string, value: string) {
  try {
    localStorage.setItem(key, value)
  } catch {
    // Dann gilt die Wahl eben nur bis zum Neuladen.
  }
}
