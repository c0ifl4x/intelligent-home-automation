import { AppOpCode } from './opcodes';

export interface WsHandlerContext {
  forceLogout: () => void;
  markHeartbeatAck: () => void;
}

export interface WsMessageHandler<T = unknown> {
  readonly op: number;
  handle(data: T | null, ctx: WsHandlerContext): void | Promise<void>;
}

export class HeartbeatHandler implements WsMessageHandler<null> {
  readonly op = AppOpCode.HEARTBEAT;

  handle(_data: null, ctx: WsHandlerContext): void {
    ctx.markHeartbeatAck();
  }
}

export class ForceLogoutHandler implements WsMessageHandler<null> {
  readonly op = AppOpCode.FORCE_LOGOUT;

  handle(_data: null, ctx: WsHandlerContext): void {
    ctx.forceLogout();
  }
}

export class WsHandlerRegistry {
  private readonly handlers = new Map<number, WsMessageHandler<any>>();

  register(handler: WsMessageHandler<any>): this {
    this.handlers.set(handler.op, handler);
    return this;
  }

  resolve(op: number): WsMessageHandler<any> | undefined {
    return this.handlers.get(op);
  }
}
