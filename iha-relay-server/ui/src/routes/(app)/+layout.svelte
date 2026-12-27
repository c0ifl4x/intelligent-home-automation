<script lang="ts">
  import { bootstrapAppSession, syncAppRouteGuard } from '#lib/auth/guard.svelte.ts';
  import { session } from '#lib/auth/session.svelte.ts';
  import AppShell from '#lib/components/app/AppShell.svelte';
  import RouteGuardLayout from '#lib/components/RouteGuardLayout.svelte';
  import { createRelayWsContext } from '#lib/ws/context.svelte.ts';
  import { onDestroy } from 'svelte';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';

  let { children } = $props();

  const wsUrl = `${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/v1`;

  const ws = createRelayWsContext({
    url: wsUrl,
    heartbeatIntervalMs: 15_000,
    onForceLogout: async () => {
      session.authenticated = false;
      syncAppRouteGuard(page.url.pathname);
      await goto(resolve('/(auth)/login'));
    }
  });

  $effect(() => {
    if (session.loaded && session.authenticated) {
      ws.connect();
    } else {
      ws.disconnect();
    }
  });

  onDestroy(() => {
    ws.disconnect();
  });
</script>

<RouteGuardLayout
  bootstrap={bootstrapAppSession}
  canRender={() => session.authenticated}
  shell={AppShell}
  sync={syncAppRouteGuard}
>
  {@render children()}
</RouteGuardLayout>
