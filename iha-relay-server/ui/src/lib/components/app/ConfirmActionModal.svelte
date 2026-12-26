<script lang="ts">
  import { Modal } from 'carbon-components-svelte';
  import type { Snippet } from 'svelte';

  interface Props {
    open: boolean;
    heading: string;
    primaryText: string;
    secondaryText?: string;
    danger?: boolean;
    onConfirm: () => void;
    onCancel: () => void;
    children: Snippet;
  }

  let {
    open,
    heading,
    primaryText,
    secondaryText = 'Cancel',
    danger = true,
    onConfirm,
    onCancel,
    children
  }: Props = $props();
</script>

<Modal
  {danger}
  modalHeading={heading}
  on:click:button--secondary={onCancel}
  on:close={onCancel}
  on:submit={onConfirm}
  {open}
  primaryButtonText={primaryText}
  secondaryButtonText={secondaryText}
>
  {@render children()}
</Modal>
