import { Client } from '@stomp/stompjs'
import type { LiveEvent } from './types'

export interface LiveHandlers {
  connected: () => void
  disconnected: () => void
  event: (event: LiveEvent) => void
}

/** WebSocket-Verbindung mit automatischem Neuaufbau. Der Client lauscht nur, Aktionen laufen über REST. */
export function connectLive(handlers: LiveHandlers): () => void {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
  const client = new Client({
    brokerURL: `${scheme}://${location.host}/ws`,
    reconnectDelay: 2000,
    heartbeatIncoming: 15_000,
    heartbeatOutgoing: 15_000,
    onConnect: () => {
      const receive = (message: { body: string }) => handlers.event(JSON.parse(message.body) as LiveEvent)
      client.subscribe('/user/queue/state', receive)
      client.subscribe('/topic/global', receive)
      handlers.connected()
    },
    onWebSocketClose: () => handlers.disconnected(),
  })
  client.activate()
  return () => void client.deactivate()
}
