<script lang="ts">
  import { serverInfoApi, type ServerInfoResponse } from '#lib/api/route/server-info.ts';
  import { Link, Stack, Tile } from 'carbon-components-svelte';
  import { onMount } from 'svelte';

  let info = $state<ServerInfoResponse | null>(null);

  const formatter = new Intl.DateTimeFormat('en-US', {
    dateStyle: 'medium',
    timeStyle: 'medium',
    timeZone: 'UTC'
  });

  function formatTimestamp(timestampMs: number): string {
    if (!Number.isFinite(timestampMs) || timestampMs <= 0) {
      return 'N/A';
    }
    return `${formatter.format(new Date(timestampMs))} UTC`;
  }

  onMount(async () => {
    info = await serverInfoApi.get();
  });
</script>

{#if info}
  <Tile>
    <Stack gap={2}>
      <p class="bx--type-helper-text-01">
        IDS relay server compilation:
        <Link
          href={`https://github.com/milosz08/intelligent-doorbell-system/commit/${info.compilationLongHash}`}
          target="_blank"
          rel="noopener noreferrer"
        >
          {info.compilationHash}
        </Link>
      </p>
      <p class="bx--type-helper-text-01">Last update: {formatTimestamp(info.timestampMs)}</p>
    </Stack>
  </Tile>
{/if}
