<script lang="ts">
  import { formatPageTitle, setPageTitle } from '#lib/ui/title.svelte.ts';

  let { title }: { title: string } = $props();

  $effect(() => {
    setPageTitle(title);
  });
</script>

<svelte:head>
  <title>{formatPageTitle(title)}</title>
</svelte:head>
