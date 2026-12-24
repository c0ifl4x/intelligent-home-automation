import { CODE_TO_FIELD, ERROR_MESSAGES, type ApiErrorCode } from '#lib/api/error-codes.ts';

interface ApiErrorBody {
  status?: number;
  error?: string;
  message?: string;
  code?: string;
  details?: Record<string, string>;
}

interface MappedApiError {
  code?: ApiErrorCode;
  message: string;
  field?: string;
  fieldMessage?: string;
}

class ApiRequestError extends Error {
  readonly status: number;
  readonly errorName?: string;
  readonly code?: ApiErrorCode;
  readonly rawCode?: string;
  readonly details: Record<string, string>;

  constructor(status: number, body: ApiErrorBody) {
    const rawCode = body.code ?? body.message;
    super(body.message ?? `HTTP ${status}`);
    this.status = status;
    this.errorName = body.error;
    this.rawCode = rawCode;
    this.code = isApiErrorCode(rawCode) ? rawCode : undefined;
    this.details = body.details ?? {};
  }
}

function isApiErrorCode(value: string | undefined): value is ApiErrorCode {
  return value !== undefined && value in ERROR_MESSAGES;
}

export function isApiError(err: unknown, status?: number): err is ApiRequestError {
  return err instanceof ApiRequestError && (status === undefined || err.status === status);
}

async function parseError(res: Response): Promise<ApiRequestError> {
  const body = (await res.json().catch(() => ({}))) as ApiErrorBody;
  return new ApiRequestError(body.status ?? res.status, body);
}

export function mapApiError(err: unknown, fallback = 'Unexpected error occurred.'): MappedApiError {
  if (!(err instanceof ApiRequestError)) {
    return { message: fallback };
  }
  const message = err.code
    ? ERROR_MESSAGES[err.code]
    : err.rawCode || err.message || `Request failed (HTTP ${err.status}).`;

  const field = err.details.field ?? (err.code ? CODE_TO_FIELD[err.code] : undefined);

  return {
    code: err.code,
    message,
    field,
    fieldMessage: field ? (err.details.reason ?? message) : undefined
  };
}

interface RequestOptions extends Omit<RequestInit, 'body'> {
  json?: unknown;
  ignoreStatuses?: number[];
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { json, ignoreStatuses, headers, ...init } = options;

  const res = await fetch(path, {
    credentials: 'include',
    ...init,
    headers: {
      ...(json !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...headers
    },
    body: json !== undefined ? JSON.stringify(json) : undefined
  });
  if (ignoreStatuses?.includes(res.status)) {
    return undefined as T;
  }
  if (!res.ok) {
    throw await parseError(res);
  }
  if (res.status === 204) {
    return undefined as T;
  }
  return (await res.json()) as T;
}

export type ApiPath = `/${string}`;
export type ApiEndpointPath = ApiPath | '';

export type ApiModule<TBasePath extends ApiPath = ApiPath> = {
  readonly basePath: TBasePath;
  readonly [key: string]: TBasePath | ((...args: never[]) => unknown);
};

export function createApiClient<TBasePath extends ApiPath>(basePath: TBasePath) {
  return {
    basePath,
    request: <T>(path: ApiEndpointPath = '', options: RequestOptions = {}) => request<T>(`${basePath}${path}`, options)
  };
}
