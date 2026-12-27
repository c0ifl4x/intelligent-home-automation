import {
  ForceLogoutHandler,
  HeartbeatHandler,
  WsHandlerRegistry,
  type WsHandlerContext,
  type WsMessageHandler
} from './handlers';
import { AppOpCode, type WsMessage } from './opcodes';

export interface RelayWsClientOptions {
  url: string;
  heartbeatIntervalMs?: number;
  reconnectDelayMs?: number;
  onForceLogout?: () => void | Promise<void>;
  onStatusChange?: (connected: boolean) => void;
  onHeartbeatAck?: (timestampMs: number) => void;
}

export class RelayWsClient {
  private socket: WebSocket | null = null;
  private heartbeatTimer: ReturnType<typeof setInterval> | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private readonly registry = new WsHandlerRegistry();

  private closedManually = false;
  private forcedLogout = false;

  private readonly handlerContext: WsHandlerContext = {
    forceLogout: () => this.triggerForceLogout(),
    markHeartbeatAck: () => this.options.onHeartbeatAck?.(Date.now())
  };

  constructor(private readonly options: RelayWsClientOptions) {
    this.registry.register(new HeartbeatHandler()).register(new ForceLogoutHandler());
  }

  registerHandler(handler: WsMessageHandler<any>): void {
    this.registry.register(handler);
  }

  connect(): void {
    this.closedManually = false;
    this.forcedLogout = false;
    this.clearTimers();

    const ws = new WebSocket(this.options.url);
    this.socket = ws;

    ws.addEventListener('open', () => {
      this.options.onStatusChange?.(true);
      this.startHeartbeat();
    });
    ws.addEventListener('message', (event) => {
      void this.dispatchMessage(String(event.data));
    });
    ws.addEventListener('close', (event) => {
      this.stopHeartbeat();
      this.socket = null;
      this.options.onStatusChange?.(false);
      if (event.code === 1008 && !this.forcedLogout) {
        this.triggerForceLogout();
        return;
      }
      this.scheduleReconnect();
    });
    ws.addEventListener('error', () => {
      this.stopHeartbeat();
      this.options.onStatusChange?.(false);
    });
  }

  send<T = unknown>(op: number, data: T | null = null): void {
    if (!this.socket || this.socket.readyState !== WebSocket.OPEN) return;
    const payload: WsMessage<T> = { op, data };
    this.socket.send(JSON.stringify(payload));
  }

  disconnect(): void {
    this.closedManually = true;
    this.clearTimers();
    if (this.socket) {
      this.socket.close(1000, 'Client closed');
      this.socket = null;
    }
    this.options.onStatusChange?.(false);
  }

  private async dispatchMessage(raw: string): Promise<void> {
    let message: WsMessage;
    try {
      message = JSON.parse(raw) as WsMessage;
    } catch {
      return;
    }
    if (typeof message.op !== 'number') {
      return;
    }
    const handler = this.registry.resolve(message.op);
    if (!handler) {
      return;
    }
    await handler.handle(message.data ?? null, this.handlerContext);
  }

  private triggerForceLogout(): void {
    if (this.forcedLogout) {
      return;
    }
    this.forcedLogout = true;
    this.clearTimers();
    if (this.socket) {
      this.socket.close(1000, 'Forced logout');
      this.socket = null;
    }
    this.options.onStatusChange?.(false);
    void this.options.onForceLogout?.();
  }

  private startHeartbeat(): void {
    this.stopHeartbeat();
    const interval = this.options.heartbeatIntervalMs ?? 15_000;
    this.heartbeatTimer = setInterval(() => {
      this.send(AppOpCode.HEARTBEAT, null);
    }, interval);
  }

  private stopHeartbeat(): void {
    if (this.heartbeatTimer !== null) {
      clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
  }

  private scheduleReconnect(): void {
    if (this.closedManually || this.forcedLogout) {
      return;
    }
    const delay = this.options.reconnectDelayMs ?? 3_000;
    this.reconnectTimer = setTimeout(() => {
      this.connect();
    }, delay);
  }

  private clearTimers(): void {
    this.stopHeartbeat();
    if (this.reconnectTimer !== null) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }
}
