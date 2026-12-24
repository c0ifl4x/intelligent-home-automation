<script generics="T" lang="ts">
  import { InlineNotification, Loading } from 'carbon-components-svelte';
  import type { Snippet } from 'svelte';

  interface Props {
    data: T | null;
    loading: boolean;
    error: string | null;
    errorTitle?: string;
    children: Snippet<[T]>;
  }

  let { data, loading, error, errorTitle = 'Error', children }: Props = $props();
</script>

{#if error}
  <InlineNotification kind="error" title={errorTitle} subtitle={error} hideCloseButton />
{/if}

{#if loading}
  <Loading small withOverlay={false} />
{:else if data !== null}
  {@render children(data)}
{/if}
