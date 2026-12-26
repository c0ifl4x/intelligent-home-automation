<script lang="ts">
  import { session } from '#lib/auth/session.svelte.ts';
  import { Loading } from 'carbon-components-svelte';
  import { onMount, type Component, type Snippet } from 'svelte';
  import { page } from '$app/state';

  interface Props {
    shell: Component<{ children: Snippet }>;
    canRender: (pathname: string) => boolean;
    bootstrap: (pathname: string) => Promise<void>;
    sync: (pathname: string) => void;
    children: Snippet;
  }

  let { shell, canRender, bootstrap, sync, children }: Props = $props();

  const viewState = $derived.by(() => {
    if (!session.loaded) {
      return 'loading';
    }
    return canRender(page.url.pathname) ? 'ready' : 'blocked';
  });

  const ActiveView = $derived(viewState === 'loading' ? Loading : viewState === 'ready' ? shell : null);
  const viewProps = $derived(viewState === 'loading' ? { withOverlay: true } : {});

  onMount(() => {
    void bootstrap(page.url.pathname);
  });

  $effect(() => {
    sync(page.url.pathname);
  });
</script>

{#if ActiveView}
  <ActiveView {...viewProps}>{@render children()}</ActiveView>
{/if}
