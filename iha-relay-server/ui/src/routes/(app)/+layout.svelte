<script lang="ts">
  import { bootstrapAppSession, syncAppRouteGuard } from '#lib/auth/guard.svelte.ts';
  import { session } from '#lib/auth/session.svelte.ts';
  import AppShell from '#lib/components/AppShell.svelte';
  import { Loading } from 'carbon-components-svelte';
  import { onMount } from 'svelte';
  import { page } from '$app/state';

  let { children } = $props();

  const viewState = $derived.by(() => {
    if (!session.loaded) return 'loading';
    return session.authenticated ? 'ready' : 'blocked';
  });

  const VIEWS = {
    loading: Loading,
    ready: AppShell,
    blocked: null
  } as const;

  const ActiveView = $derived(VIEWS[viewState]);
  const viewProps = $derived(viewState === 'loading' ? { withOverlay: true } : {});

  onMount(() => {
    void bootstrapAppSession(page.url.pathname);
  });

  $effect(() => {
    syncAppRouteGuard(page.url.pathname);
  });
</script>

{#if ActiveView}
  <ActiveView {...viewProps}>{@render children()}</ActiveView>
{/if}
