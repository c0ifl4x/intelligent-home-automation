<script lang="ts">
  import { bootstrapAuthSession, syncAuthRouteGuard } from '#lib/auth/guard.svelte.ts';
  import { session } from '#lib/auth/session.svelte.ts';
  import ServerFooter from '#lib/components/ServerFooter.svelte';
  import { Column, Content, Grid, Loading, Row, Stack } from 'carbon-components-svelte';
  import { onMount } from 'svelte';
  import { page } from '$app/state';

  let { children } = $props();

  onMount(() => {
    void bootstrapAuthSession(page.url.pathname);
  });

  $effect(() => {
    syncAuthRouteGuard(page.url.pathname);
  });
</script>

{#if !session.loaded}
  <Loading withOverlay={true} />
{:else if !session.authenticated || page.url.pathname !== '/login'}
  <Content>
    <Grid>
      <Row>
        <Column lg={{ span: 6, offset: 5 }} md={{ span: 6, offset: 1 }} sm={4}>
          <Stack gap={5}>
            {@render children()}
            <ServerFooter />
          </Stack>
        </Column>
      </Row>
    </Grid>
  </Content>
{/if}
