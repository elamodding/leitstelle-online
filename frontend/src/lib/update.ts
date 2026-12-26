/** So lange gilt ein angekündigtes Update höchstens, wie auf dem Server. */
const UPDATE_MS = 30 * 60_000
const KEY = 'updateAt'

export const isRecent = (at: string | undefined, now: number) => !!at && now - new Date(at).getTime() < UPDATE_MS

/** Merkt sich ein angekündigtes Update, damit die Seite auch nach dem Neuladen weiß, warum der Server nicht antwortet. */
export function rememberUpdate(at: string | undefined) {
  if (at) localStorage.setItem(KEY, at)
  else localStorage.removeItem(KEY)
}

export const rememberedUpdate = () => localStorage.getItem(KEY) ?? undefined
