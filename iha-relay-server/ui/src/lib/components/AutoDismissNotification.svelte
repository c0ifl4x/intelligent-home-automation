<script lang="ts">
  import { InlineNotification } from 'carbon-components-svelte';
  import type { ComponentProps } from 'svelte';

  type Kind = ComponentProps<InlineNotification>['kind'];

  interface Props {
    message: string | null;
    kind?: Kind;
    title: string;
    durationMs?: number;
    onDismiss?: () => void;
  }

  let { message, kind = 'success', title, durationMs = 4000, onDismiss }: Props = $props();

  $effect(() => {
    if (!message || durationMs <= 0) {
      return;
    }

    const timer = window.setTimeout(() => {
      onDismiss?.();
    }, durationMs);

    return () => {
      window.clearTimeout(timer);
    };
  });
</script>

{#if message}
  <InlineNotification {kind} {title} subtitle={message} on:close={() => onDismiss?.()} />
{/if}
