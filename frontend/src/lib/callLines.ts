import type { Line } from '../telephone'
import { questionLabel } from './call'
import type { CrewCall, Mission } from './types'

/** Eine Zeile und ihre Stelle im Gespräch, 0 ist die Begrüßung. */
export type CallLine = Line & { at: number }

export const GREETING = 'Notruf Feuerwehr, Rettungsdienst und Polizei, bitte sprechen.'
export const lineKey = (kind: 'call' | 'crew', id: number, at: number) => `${kind}:${id}:${at}`
export const conversationOf = (key: string) => key.slice(0, key.lastIndexOf(':'))

/** Das ganze Gespräch eines Notrufs in der Reihenfolge, in der gesprochen wurde. @param real der Server hat echte Stimmen */
export function callLines({ id, call }: Pick<Mission, 'id' | 'call'>, real: boolean): CallLine[] {
  if (!call?.answered) return []
  const turns = [{ said: GREETING, text: call.opening }, ...call.answers.map((a) => ({ said: a.said ?? questionLabel(a.topics[0]!), text: a.text }))]
  return turns.flatMap(({ said, text }, at): CallLine[] => [
    { at, text: said, speaker: 'CONTROL', seed: 0 },
    {
      at, text, key: lineKey('call', id, at), speaker: call.speaker ?? 'FEMALE', seed: id, opening: call.opening,
      source: real ? `/api/v1/missions/${id}/call/voice/${at}` : undefined,
    },
  ])
}

export const crewLine = (call: CrewCall, at: number, real: boolean): CallLine => ({
  at, text: at ? call.talk[at - 1]!.reply : call.opening, key: lineKey('crew', call.id, at), speaker: 'CREW', seed: call.vehicleId,
  source: real ? `/api/v1/crew-calls/${call.id}/voice/${at}` : undefined,
})
