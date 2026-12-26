<script lang="ts">
  import { bootstrapAuthSession, syncAuthRouteGuard } from '#lib/auth/guard.svelte.ts';
  import { ROUTES } from '#lib/auth/routes.ts';
  import { session } from '#lib/auth/session.svelte.ts';
  import AuthShell from '#lib/components/auth/AuthShell.svelte';
  import RouteGuardLayout from '#lib/components/RouteGuardLayout.svelte';

  let { children } = $props();
</script>

<RouteGuardLayout
  bootstrap={bootstrapAuthSession}
  canRender={(pathname) => !session.authenticated || pathname !== ROUTES.login.path}
  shell={AuthShell}
  sync={syncAuthRouteGuard}
>
  {@render children()}
</RouteGuardLayout>
