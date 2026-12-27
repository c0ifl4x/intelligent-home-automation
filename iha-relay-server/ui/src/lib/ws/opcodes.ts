export function combineOpCode(category: number, action: number): number {
  return ((category << 16) | (action & 0xffff)) >>> 0;
}

export const AppOpCode = {
  FORCE_LOGOUT: combineOpCode(0, 2), // 2
  HEARTBEAT: combineOpCode(1, 1) // 65537
} as const;

export interface WsMessage<T = unknown> {
  op: number;
  data?: T | null;
}
