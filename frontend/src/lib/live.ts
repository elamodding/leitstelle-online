import { Client } from '@stomp/stompjs'

export interface LiveHandlers<E> {
  connected: () => void
  disconnected: () => void
  event: (event: E) => void
}

/** WebSocket-Verbindung mit automatischem Neuaufbau. Der Client lauscht nur, Aktionen laufen über REST. */
export function connectLive<E>(topics: string[], handlers: LiveHandlers<E>): () => void {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
  const client = new Client({
    brokerURL: `${scheme}://${location.host}/ws`,
    reconnectDelay: 2000,
    heartbeatIncoming: 15_000,
    heartbeatOutgoing: 15_000,
    onConnect: () => {
      const receive = (message: { body: string }) => handlers.event(JSON.parse(message.body) as E)
      topics.forEach((topic) => client.subscribe(topic, receive))
      handlers.connected()
    },
    onWebSocketClose: () => handlers.disconnected(),
  })
  client.activate()
  return () => void client.deactivate()
}
