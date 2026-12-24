<script lang="ts">
  import { dashboardApi } from '#lib/api/route/dashboard.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { Stack, Tile } from 'carbon-components-svelte';
  import { onMount } from 'svelte';

  const dashboard = createAsyncResource({
    loader: dashboardApi.get,
    requireAuth: true,
    fallbackError: 'Failed to load dashboard metadata.'
  });

  onMount(() => {
    void dashboard.load();
  });
</script>

<PageTitle title="Dashboard" />

<Stack gap={5}>
  <Tile>
    <Stack gap={2}>
      <h3 class="bx--type-productive-heading-02">Network metadata</h3>
      <AsyncView data={dashboard.data} error={dashboard.error} loading={dashboard.loading}>
        {#snippet children(data)}
          <p>Server IP: {data.serverIp}</p>
          <p>mDNS service: {data.mdnsServiceName}</p>
        {/snippet}
      </AsyncView>
    </Stack>
  </Tile>
</Stack>
