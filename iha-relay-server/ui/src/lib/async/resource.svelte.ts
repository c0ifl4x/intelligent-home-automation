import { isApiError } from '#lib/api/client.ts';
import { refreshSession, session } from '#lib/auth/session.svelte.ts';
import { goto } from '$app/navigation';
import { resolve } from '$app/paths';

interface AsyncResourceOptions<T> {
  loader: () => Promise<T>;
  fallbackError?: string;
  requireAuth?: boolean;
  onUnauthorized?: () => Promise<void> | void;
}

async function defaultUnauthorizedRedirect(): Promise<void> {
  await refreshSession();
  if (!session.authenticated) {
    await goto(resolve('/(auth)/login'), { replace: true });
  }
}

export function createAsyncResource<T>(options: AsyncResourceOptions<T>) {
  let data = $state<T | null>(null);
  let loading = $state(true);
  let error = $state<string | null>(null);

  async function load(): Promise<T | null> {
    loading = true;
    error = null;
    try {
      if (options.requireAuth) {
        if (!session.loaded) {
          await refreshSession();
        }
        if (!session.authenticated) {
          await goto(resolve('/(auth)/login'), { replace: true });
          return null;
        }
      }
      const result = await options.loader();
      data = result;
      return result;
    } catch (err) {
      if (isApiError(err, 401)) {
        await (options.onUnauthorized ?? defaultUnauthorizedRedirect)();
        return null;
      }
      error = options.fallbackError ?? 'Failed to load data.';
      return null;
    } finally {
      loading = false;
    }
  }

  return {
    get data() {
      return data;
    },
    get loading() {
      return loading;
    },
    get error() {
      return error;
    },
    load
  };
}
