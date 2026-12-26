<script lang="ts">
  import ServerFooter from '#lib/components/ServerFooter.svelte';
  import { Column, Content, Grid, Row, Stack } from 'carbon-components-svelte';
  import type { Snippet } from 'svelte';

  interface Props {
    children: Snippet;
  }

  let { children }: Props = $props();
</script>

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
