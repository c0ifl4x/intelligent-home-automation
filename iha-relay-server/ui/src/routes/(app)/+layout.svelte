<script lang="ts">
  import { bootstrapAppSession, syncAppRouteGuard } from '#lib/auth/guard.svelte.ts';
  import { session } from '#lib/auth/session.svelte.ts';
  import AppShell from '#lib/components/app/AppShell.svelte';
  import RouteGuardLayout from '#lib/components/RouteGuardLayout.svelte';

  let { children } = $props();
</script>

<RouteGuardLayout
  bootstrap={bootstrapAppSession}
  canRender={() => session.authenticated}
  shell={AppShell}
  sync={syncAppRouteGuard}
>
  {@render children()}
</RouteGuardLayout>
