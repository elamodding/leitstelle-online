/** Erst deutlich unter der Grenze gibt es wieder einzelne Bilder, sonst spränge die Darstellung hin und her. */
export const isCrowded = (count: number, limit: number, before: boolean) => count > (before ? limit * 0.8 : limit)
