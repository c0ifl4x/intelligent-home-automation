<script lang="ts">
  import { StructuredListCell, StructuredListRow } from 'carbon-components-svelte';
  import type { Snippet } from 'svelte';

  interface Props {
    label: string;
    value?: string | number | null;
    children?: Snippet;
  }

  let { label, value, children }: Props = $props();
</script>

<StructuredListRow>
  <StructuredListCell><strong>{label}</strong></StructuredListCell>
  <StructuredListCell>
    {#if children}
      {@render children()}
    {:else}
      {value ?? '-'}
    {/if}
  </StructuredListCell>
</StructuredListRow>
