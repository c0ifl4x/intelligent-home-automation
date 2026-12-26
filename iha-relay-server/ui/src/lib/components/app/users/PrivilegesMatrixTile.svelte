<script lang="ts">
  import {
    Checkbox,
    CodeSnippet,
    Stack,
    StructuredList,
    StructuredListBody,
    StructuredListCell,
    StructuredListHead,
    StructuredListRow,
    Tile
  } from 'carbon-components-svelte';

  export interface PrivilegeRowItem {
    name: string;
    bitmask: string;
    bit: number;
    isAdmin: boolean;
    usersCount?: number;
  }

  interface Props {
    title?: string;
    description?: string;
    items: readonly PrivilegeRowItem[];
    mode?: 'toggle' | 'count';
    selected?: readonly string[];
    disabled?: boolean;
    activeLabel?: string;
    onToggle?: (name: string, checked: boolean) => void;
  }

  let {
    title = 'Privileges',
    description,
    items,
    mode = 'toggle',
    selected = [],
    disabled = false,
    activeLabel = 'Enabled',
    onToggle
  }: Props = $props();
</script>

<Tile>
  <Stack gap={3}>
    <h3 class="bx--type-productive-heading-02">{title}</h3>
    {#if description}
      <p>{description}</p>
    {/if}
    <StructuredList>
      <StructuredListHead>
        <StructuredListRow head>
          <StructuredListCell head>Privilege name</StructuredListCell>
          <StructuredListCell head>Bitmask</StructuredListCell>
          <StructuredListCell head>Raw value</StructuredListCell>
          <StructuredListCell head>Is admin</StructuredListCell>
          <StructuredListCell head>{mode === 'count' ? 'Users count' : activeLabel}</StructuredListCell>
        </StructuredListRow>
      </StructuredListHead>
      <StructuredListBody>
        {#each items as perm (perm.name)}
          <StructuredListRow>
            <StructuredListCell>{perm.name}</StructuredListCell>
            <StructuredListCell>
              <CodeSnippet type="inline">{perm.bitmask}</CodeSnippet>
            </StructuredListCell>
            <StructuredListCell>{perm.bit}</StructuredListCell>
            <StructuredListCell>
              <Checkbox checked={perm.isAdmin} disabled />
            </StructuredListCell>
            <StructuredListCell>
              {#if mode === 'count'}
                {perm.usersCount ?? 0}
              {:else}
                <Checkbox
                  checked={selected.includes(perm.name)}
                  {disabled}
                  on:check={(event) => onToggle?.(perm.name, Boolean(event.detail))}
                />
              {/if}
            </StructuredListCell>
          </StructuredListRow>
        {/each}
      </StructuredListBody>
    </StructuredList>
  </Stack>
</Tile>
