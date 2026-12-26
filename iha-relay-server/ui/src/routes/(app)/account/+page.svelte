<script lang="ts">
  import { sessionsApi, type SessionsListResponse, type SessionSummaryDto } from '#lib/api/route/sessions.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import { ensureSessionLoaded, refreshSession, session } from '#lib/auth/session.svelte.ts';
  import KeyValueRow from '#lib/components/app/KeyValueRow.svelte';
  import PageNotices from '#lib/components/app/PageNotices.svelte';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { formatUserAgent } from '#lib/format/user-agent.ts';
  import {
    Button,
    CodeSnippet,
    Modal,
    Stack,
    StructuredList,
    StructuredListBody,
    StructuredListCell,
    StructuredListHead,
    StructuredListRow,
    Tag,
    Tile
  } from 'carbon-components-svelte';
  import { onMount } from 'svelte';

  let notice = $state<string | null>(null);
  let actionError = $state<string | null>(null);
  let busy = $state(false);
  let pendingRevokeSession = $state<SessionSummaryDto | null>(null);
  let pendingRevokeOthers = $state(false);

  const sessionsResource = createAsyncResource<SessionsListResponse>({
    loader: () => sessionsApi.list(),
    requireAuth: true,
    fallbackError: 'Failed to load active sessions.'
  });

  const hasOtherSessions = $derived((sessionsResource.data?.sessions ?? []).some((item) => !item.isCurrent));

  function formatDate(value: string): string {
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
  }

  async function reloadAll(): Promise<void> {
    actionError = null;
    await ensureSessionLoaded();
    await refreshSession();
    await sessionsResource.load();
  }

  async function confirmRevokeSession(): Promise<void> {
    if (!pendingRevokeSession) {
      return;
    }
    const target = pendingRevokeSession;
    pendingRevokeSession = null;
    if (target.isCurrent) {
      return;
    }
    actionError = null;
    notice = null;
    busy = true;
    try {
      await sessionsApi.revoke(target.id);
      notice = `Session "${target.id.slice(0, 8)}..." revoked.`;
      await sessionsResource.load();
    } catch (err) {
      actionError = err instanceof Error ? err.message : 'Failed to revoke session.';
    } finally {
      busy = false;
    }
  }

  async function confirmRevokeOthers(): Promise<void> {
    pendingRevokeOthers = false;
    actionError = null;
    notice = null;
    busy = true;
    try {
      const result = await sessionsApi.revokeOthers();
      notice = `Revoked ${result.revokedCount} other session(s).`;
      await sessionsResource.load();
    } catch (err) {
      actionError = err instanceof Error ? err.message : 'Failed to revoke other sessions.';
    } finally {
      busy = false;
    }
  }

  onMount(() => {
    void reloadAll();
  });
</script>

<PageTitle title="Account and sessions" />

<Stack gap={5}>
  <PageNotices
    error={actionError}
    errorTitle="Action failed"
    {notice}
    onClearError={() => {
      actionError = null;
    }}
    onClearNotice={() => {
      notice = null;
    }}
  />
  <Stack gap={3} orientation="horizontal">
    <Button disabled={sessionsResource.loading || busy} kind="secondary" on:click={reloadAll}>Refresh</Button>
    <Button
      disabled={sessionsResource.loading || busy || !hasOtherSessions}
      kind="danger-tertiary"
      on:click={() => {
        pendingRevokeOthers = true;
      }}
    >
      Revoke other sessions
    </Button>
  </Stack>
  <Tile>
    <Stack gap={3}>
      <h3 class="bx--type-productive-heading-02">Account details</h3>
      {#if session.user}
        <StructuredList>
          <StructuredListBody>
            <KeyValueRow label="User ID" value={session.user.id} />
            <KeyValueRow label="Username" value={session.user.username} />
            <KeyValueRow label="Status" value={session.user.isActive ? 'Active' : 'Inactive'} />
            <KeyValueRow label="System account" value={session.user.isSystemAccount ? 'Yes' : 'No'} />
            <KeyValueRow label="Permissions mask" value={session.user.permissionsMask} />
            <KeyValueRow label="Permissions">
              {#if session.permissions.length > 0}
                <Stack gap={2} orientation="horizontal">
                  {#each session.permissions as permission (permission)}
                    <Tag type="cool-gray">{permission}</Tag>
                  {/each}
                </Stack>
              {:else}
                <span>-</span>
              {/if}
            </KeyValueRow>
            <KeyValueRow label="Role" value={session.isAdmin ? 'Admin' : 'Standard'} />
          </StructuredListBody>
        </StructuredList>
      {/if}
    </Stack>
  </Tile>
  <AsyncView data={sessionsResource.data} error={sessionsResource.error} loading={sessionsResource.loading}>
    {#snippet children(payload)}
      <Tile>
        <Stack gap={3}>
          <h3 class="bx--type-productive-heading-02">Active sessions</h3>
          <StructuredList>
            <StructuredListHead>
              <StructuredListRow head>
                <StructuredListCell head>Session ID</StructuredListCell>
                <StructuredListCell head>User agent</StructuredListCell>
                <StructuredListCell head>Created at</StructuredListCell>
                <StructuredListCell head>Expires at</StructuredListCell>
                <StructuredListCell head noWrap>Action</StructuredListCell>
              </StructuredListRow>
            </StructuredListHead>
            <StructuredListBody>
              {#each payload.sessions as item (item.id)}
                <StructuredListRow>
                  <StructuredListCell>
                    <Stack gap={2} orientation="horizontal">
                      <CodeSnippet type="inline">{item.id}</CodeSnippet>
                      {#if item.isCurrent}
                        <Tag type="green">Current</Tag>
                      {/if}
                    </Stack>
                  </StructuredListCell>
                  <StructuredListCell>
                    {@const parsedUa = formatUserAgent(item.userAgent)}
                    <Stack gap={1}>
                      <span>{parsedUa.summary}</span>
                      {#if parsedUa.raw && parsedUa.summary !== parsedUa.raw}
                        <span class="bx--type-helper-text" title={parsedUa.raw}>{parsedUa.raw}</span>
                      {/if}
                    </Stack>
                  </StructuredListCell>
                  <StructuredListCell>{formatDate(item.createdAt)}</StructuredListCell>
                  <StructuredListCell>{formatDate(item.expiresAt)}</StructuredListCell>
                  <StructuredListCell noWrap>
                    <Button
                      disabled={item.isCurrent || busy}
                      kind="danger-tertiary"
                      size="small"
                      on:click={() => {
                        pendingRevokeSession = item;
                      }}
                    >
                      Revoke
                    </Button>
                  </StructuredListCell>
                </StructuredListRow>
              {/each}
            </StructuredListBody>
          </StructuredList>
        </Stack>
      </Tile>
    {/snippet}
  </AsyncView>
</Stack>

<Modal
  danger
  modalHeading="Revoke session"
  on:click:button--secondary={() => {
    pendingRevokeSession = null;
  }}
  on:close={() => {
    pendingRevokeSession = null;
  }}
  on:submit={confirmRevokeSession}
  open={pendingRevokeSession !== null}
  primaryButtonText="Revoke"
  secondaryButtonText="Cancel"
>
  {#if pendingRevokeSession}
    <p>
      Are you sure you want to revoke session <strong>{pendingRevokeSession.id}</strong>?
    </p>
  {/if}
</Modal>

<Modal
  danger
  modalHeading="Revoke other sessions"
  on:click:button--secondary={() => {
    pendingRevokeOthers = false;
  }}
  on:close={() => {
    pendingRevokeOthers = false;
  }}
  on:submit={confirmRevokeOthers}
  open={pendingRevokeOthers}
  primaryButtonText="Revoke all others"
  secondaryButtonText="Cancel"
>
  <p>Are you sure you want to revoke all active sessions except the current one?</p>
</Modal>
