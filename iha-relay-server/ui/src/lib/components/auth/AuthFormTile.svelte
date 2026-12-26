<script lang="ts">
  import { Form, InlineNotification, Stack, Tile } from 'carbon-components-svelte';
  import type { Snippet } from 'svelte';

  interface Props {
    title: string;
    subtitle: string;
    error?: string | null;
    errorTitle?: string;
    onSubmit: (event: SubmitEvent) => void | Promise<void>;
    children: Snippet;
  }

  let { title, subtitle, error = null, errorTitle = 'Error', onSubmit, children }: Props = $props();
</script>

<Tile>
  <Stack gap={5}>
    <Stack gap={2}>
      <h3 class="bx--type-productive-heading-02">{title}</h3>
      <p>{subtitle}</p>
    </Stack>
    {#if error}
      <InlineNotification kind="error" title={errorTitle} subtitle={error} hideCloseButton />
    {/if}
    <Form on:submit={onSubmit}>
      <Stack gap={5}>
        {@render children()}
      </Stack>
    </Form>
  </Stack>
</Tile>
