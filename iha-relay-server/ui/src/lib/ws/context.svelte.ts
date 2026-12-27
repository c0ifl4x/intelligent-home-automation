import { getContext, setContext } from 'svelte';
import { RelayWsClient } from './client';
import type { WsMessageHandler } from './handlers';

const RELAY_WS_CONTEXT_KEY = Symbol('relay-ws-context');

export interface RelayWsContextValue {
  readonly connected: boolean;
  readonly lastHeartbeatAckAt: number | null;
  connect: () => void;
  disconnect: () => void;
  send: <T = unknown>(op: number, data?: T | null) => void;
  registerHandler: (handler: WsMessageHandler<any>) => void;
}

export interface CreateRelayWsContextOptions {
  url: string;
  heartbeatIntervalMs?: number;
  reconnectDelayMs?: number;
  onForceLogout: () => void | Promise<void>;
}

export function createRelayWsContext(options: CreateRelayWsContextOptions): RelayWsContextValue {
  let connected = $state(false);
  let lastHeartbeatAckAt = $state<number | null>(null);

  const client = new RelayWsClient({
    url: options.url,
    heartbeatIntervalMs: options.heartbeatIntervalMs,
    reconnectDelayMs: options.reconnectDelayMs,
    onStatusChange: (value) => {
      connected = value;
    },
    onHeartbeatAck: (timestampMs) => {
      lastHeartbeatAckAt = timestampMs;
    },
    onForceLogout: options.onForceLogout
  });

  const value: RelayWsContextValue = {
    get connected() {
      return connected;
    },
    get lastHeartbeatAckAt() {
      return lastHeartbeatAckAt;
    },
    connect: () => client.connect(),
    disconnect: () => client.disconnect(),
    send: (op, data = null) => client.send(op, data),
    registerHandler: (handler) => client.registerHandler(handler)
  };

  setContext(RELAY_WS_CONTEXT_KEY, value);
  return value;
}

export function useRelayWs(): RelayWsContextValue {
  const ctx = getContext<RelayWsContextValue | undefined>(RELAY_WS_CONTEXT_KEY);
  if (!ctx) {
    throw new Error('useRelayWs() must be used inside RelayWsContext provider');
  }
  return ctx;
}
