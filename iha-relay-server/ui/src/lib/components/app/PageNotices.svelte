<script lang="ts">
  import AutoDismissNotification from '#lib/components/AutoDismissNotification.svelte';
  import { InlineNotification, Stack } from 'carbon-components-svelte';

  interface Props {
    notice: string | null;
    error: string | null;
    errorTitle?: string;
    onClearNotice: () => void;
    onClearError: () => void;
  }

  let { notice, error, errorTitle = 'Action failed', onClearNotice, onClearError }: Props = $props();
</script>

{#if notice || error}
  <Stack gap={3}>
    {#if notice}
      <AutoDismissNotification durationMs={4000} message={notice} onDismiss={onClearNotice} title="Success" />
    {/if}
    {#if error}
      <InlineNotification kind="error" on:close={onClearError} subtitle={error} title={errorTitle} />
    {/if}
  </Stack>
{/if}
