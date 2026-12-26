<script lang="ts">
  import { type UserPrivilegesResponse } from '#lib/api/route/users.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import { togglePrivilegeSelection } from '#lib/auth/privileges.ts';
  import { ensureSessionLoaded, hasResourceAccess, session } from '#lib/auth/session.svelte.ts';
  import PageNotices from '#lib/components/app/PageNotices.svelte';
  import PrivilegesMatrixTile from '#lib/components/app/users/PrivilegesMatrixTile.svelte';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { loadUserPrivileges, parsePositiveUserId, saveUserPrivileges } from '#lib/users/user-privileges.ts';
  import { Button, InlineNotification, Stack } from 'carbon-components-svelte';
  import { onMount } from 'svelte';
  import { page } from '$app/state';

  let selectedPrivileges = $state<string[]>([]);
  let saving = $state(false);
  let notice = $state<string | null>(null);
  let actionError = $state<string | null>(null);

  const userId = $derived(parsePositiveUserId(page.params.id));
  const canWriteUsers = $derived(session.authenticated && hasResourceAccess('users', 'write'));

  const privilegesResource = createAsyncResource<UserPrivilegesResponse>({
    loader: async () => {
      if (userId === null) {
        throw new Error('Invalid user id.');
      }
      return loadUserPrivileges(userId, (names) => {
        selectedPrivileges = names;
      });
    },
    requireAuth: true,
    fallbackError: 'Failed to load user privileges.'
  });

  function togglePrivilege(name: string, checked: boolean): void {
    selectedPrivileges = togglePrivilegeSelection(selectedPrivileges, name, checked);
  }

  async function initPage(): Promise<void> {
    actionError = null;
    await ensureSessionLoaded();
    await privilegesResource.load();
  }

  async function handleSubmit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const data = privilegesResource.data;
    if (!data || userId === null) {
      return;
    }
    await saveUserPrivileges(
      {
        userId,
        username: data.user.username,
        privileges: selectedPrivileges,
        isSystemAccount: data.user.isSystemAccount,
        canWriteUsers
      },
      {
        setSaving: (value) => {
          saving = value;
        },
        setNotice: (value) => {
          notice = value;
        },
        setError: (value) => {
          actionError = value;
        },
        reload: () => privilegesResource.load()
      }
    );
  }

  onMount(() => {
    void initPage();
  });
</script>

<PageTitle
  title={privilegesResource.data ? `User ${privilegesResource.data.user.username} privileges` : 'User privileges'}
/>

<Stack gap={5}>
  <PageNotices
    error={actionError}
    errorTitle="Update failed"
    {notice}
    onClearError={() => {
      actionError = null;
    }}
    onClearNotice={() => {
      notice = null;
    }}
  />
  {#if privilegesResource.data?.user.isSystemAccount}
    <InlineNotification
      hideCloseButton
      kind="info"
      subtitle="Permission for system account cannot be changed."
      title="System account"
    />
  {/if}
  <Stack gap={3} orientation="horizontal">
    <Button href="/users" kind="ghost">&lt; Return</Button>
    <Button disabled={privilegesResource.loading || saving} kind="secondary" on:click={initPage}>Refresh</Button>
  </Stack>
  <AsyncView data={privilegesResource.data} error={privilegesResource.error} loading={privilegesResource.loading}>
    {#snippet children(data)}
      <form onsubmit={handleSubmit}>
        <Stack gap={5}>
          <PrivilegesMatrixTile
            activeLabel="Is active"
            disabled={!canWriteUsers || data.user.isSystemAccount || saving}
            items={data.permissions}
            mode="toggle"
            onToggle={togglePrivilege}
            selected={selectedPrivileges}
            title={`Manage privileges for: ${data.user.username}`}
          />
          <Button disabled={!canWriteUsers || data.user.isSystemAccount || saving} type="submit">
            {saving ? 'Updating...' : 'Update privileges'}
          </Button>
        </Stack>
      </form>
    {/snippet}
  </AsyncView>
</Stack>
