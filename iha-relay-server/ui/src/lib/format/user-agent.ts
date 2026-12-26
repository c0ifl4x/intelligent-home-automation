import { UAParser } from 'ua-parser-js';

export interface ParsedUserAgent {
  summary: string;
  browser: string | null;
  os: string | null;
  device: string | null;
  raw: string | null;
}

export function formatUserAgent(userAgent: string | null | undefined): ParsedUserAgent {
  const raw = userAgent?.trim() || null;
  if (!raw) {
    return { summary: '-', browser: null, os: null, device: null, raw: null };
  }
  const result = new UAParser(raw).getResult();
  const browser = [result.browser.name, result.browser.major].filter(Boolean).join(' ') || null;
  const os = [result.os.name, result.os.version].filter(Boolean).join(' ') || null;
  const device = [result.device.vendor, result.device.model].filter(Boolean).join(' ') || result.device.type || null;

  const parts = [browser, os, device].filter(Boolean);
  return {
    summary: parts.length > 0 ? parts.join(' - ') : raw,
    browser,
    os,
    device,
    raw
  };
}
