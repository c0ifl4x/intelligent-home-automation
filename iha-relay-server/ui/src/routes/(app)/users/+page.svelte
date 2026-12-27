<script lang="ts">
  import {
    usersApi,
    type RevokePasswordResponse,
    type UsersListResponse,
    type UserSummaryDto
  } from '#lib/api/route/users.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import { ensureSessionLoaded, hasResourceAccess, session } from '#lib/auth/session.svelte.ts';
  import ConfirmActionModal from '#lib/components/app/ConfirmActionModal.svelte';
  import PageNotices from '#lib/components/app/PageNotices.svelte';
  import ActivationLinkModal from '#lib/components/app/users/ActivationLinkModal.svelte';
  import PrivilegesMatrixTile from '#lib/components/app/users/PrivilegesMatrixTile.svelte';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import {
    deleteUserAccount,
    revokeUserPassword,
    toggleUserActive,
    type UserActionCallbacks
  } from '#lib/users/user-actions.ts';
  import {
    Button,
    Checkbox,
    Stack,
    StructuredList,
    StructuredListBody,
    StructuredListCell,
    StructuredListHead,
    StructuredListRow,
    Tile
  } from 'carbon-components-svelte';
  import { onMount } from 'svelte';

  let notice = $state<string | null>(null);
  let actionError = $state<string | null>(null);
  let busyUserId = $state<number | null>(null);
  let pendingDeleteUser = $state<UserSummaryDto | null>(null);
  let pendingRevokeUser = $state<UserSummaryDto | null>(null);
  let revokedActivation = $state<RevokePasswordResponse | null>(null);

  const canWriteUsers = $derived(session.authenticated && hasResourceAccess('users', 'write'));
  const loggedUserId = $derived(session.user?.id ?? null);

  const usersResource = createAsyncResource({
    loader: () => usersApi.list(),
    requireAuth: true,
    fallbackError: 'Failed to load users list.'
  });

  const actionCallbacks: UserActionCallbacks = {
    setBusyUserId: (id) => {
      busyUserId = id;
    },
    setNotice: (message) => {
      notice = message;
    },
    setError: (message) => {
      actionError = message;
    },
    reloadUsers: async () => {
      await usersResource.load();
    },
    onPasswordRevoked: (response) => {
      revokedActivation = response;
    }
  };

  function isSelf(user: UserSummaryDto): boolean {
    return loggedUserId !== null && user.id === loggedUserId;
  }

  function canMutateAccount(user: UserSummaryDto): boolean {
    return canWriteUsers && !user.isSystemAccount && !isSelf(user) && busyUserId === null;
  }

  async function reloadUsers(): Promise<void> {
    actionError = null;
    await ensureSessionLoaded();
    await usersResource.load();
  }

  async function handleToggleActive(user: UserSummaryDto): Promise<void> {
    await toggleUserActive(user, actionCallbacks);
  }

  async function confirmDelete(): Promise<void> {
    if (!pendingDeleteUser) {
      return;
    }
    const target = pendingDeleteUser;
    pendingDeleteUser = null;
    await deleteUserAccount(target, actionCallbacks);
  }

  async function confirmRevokePassword(): Promise<void> {
    if (!pendingRevokeUser) {
      return;
    }
    const target = pendingRevokeUser;
    pendingRevokeUser = null;
    await revokeUserPassword(target, actionCallbacks);
  }

  onMount(() => {
    void reloadUsers();
  });
</script>

<PageTitle title="Users management" />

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
    <Button disabled={!canWriteUsers || busyUserId !== null} href="/users/new" kind="primary">+ Add user</Button>
    <Button disabled={usersResource.loading || busyUserId !== null} kind="secondary" on:click={reloadUsers}>
      Refresh
    </Button>
  </Stack>
  <AsyncView
    data={usersResource.data as UsersListResponse | null}
    error={usersResource.error}
    loading={usersResource.loading}
  >
    {#snippet children(overview)}
      <Stack gap={5}>
        <Tile>
          <Stack gap={3}>
            <h3 class="bx--type-productive-heading-02">Users</h3>
            <StructuredList>
              <StructuredListHead>
                <StructuredListRow head>
                  <StructuredListCell head>ID</StructuredListCell>
                  <StructuredListCell head>Username</StructuredListCell>
                  <StructuredListCell head>Active</StructuredListCell>
                  <StructuredListCell head>System</StructuredListCell>
                  <StructuredListCell head>Actions</StructuredListCell>
                </StructuredListRow>
              </StructuredListHead>
              <StructuredListBody>
                {#each overview.users as user (user.id)}
                  <StructuredListRow>
                    <StructuredListCell>{user.id}</StructuredListCell>
                    <StructuredListCell>
                      {user.username}
                      {#if isSelf(user)}
                        <span class="bx--type-caption-01"> (you)</span>
                      {/if}
                    </StructuredListCell>
                    <StructuredListCell>
                      <Checkbox checked={user.isActive} disabled />
                    </StructuredListCell>
                    <StructuredListCell>
                      <Checkbox checked={user.isSystemAccount} disabled />
                    </StructuredListCell>
                    <StructuredListCell>
                      <Stack gap={2} orientation="horizontal">
                        <Button
                          disabled={busyUserId !== null}
                          href={`/users/${user.id}/privileges`}
                          kind="ghost"
                          size="small"
                        >
                          Privileges
                        </Button>
                        <Button
                          disabled={!canMutateAccount(user)}
                          kind="tertiary"
                          size="small"
                          on:click={() => handleToggleActive(user)}
                        >
                          {user.isActive ? 'Deactivate' : 'Activate'}
                        </Button>
                        <Button
                          disabled={!canMutateAccount(user)}
                          kind="tertiary"
                          size="small"
                          on:click={() => {
                            pendingRevokeUser = user;
                          }}
                        >
                          Revoke password
                        </Button>
                        <Button
                          disabled={!canMutateAccount(user)}
                          kind="danger-tertiary"
                          size="small"
                          on:click={() => {
                            pendingDeleteUser = user;
                          }}
                        >
                          Delete
                        </Button>
                      </Stack>
                    </StructuredListCell>
                  </StructuredListRow>
                {/each}
              </StructuredListBody>
            </StructuredList>
          </Stack>
        </Tile>
        <PrivilegesMatrixTile items={overview.permissions} mode="count" title="Permissions overview" />
      </Stack>
    {/snippet}
  </AsyncView>
</Stack>

<ConfirmActionModal
  danger
  heading="Delete user"
  onCancel={() => {
    pendingDeleteUser = null;
  }}
  onConfirm={confirmDelete}
  open={pendingDeleteUser !== null}
  primaryText="Delete"
>
  {#if pendingDeleteUser}
    <p>
      Are you sure you want to delete user <strong>{pendingDeleteUser.username}</strong>? This action cannot be undone.
    </p>
  {/if}
</ConfirmActionModal>

<ConfirmActionModal
  danger={false}
  heading="Revoke password"
  onCancel={() => {
    pendingRevokeUser = null;
  }}
  onConfirm={confirmRevokePassword}
  open={pendingRevokeUser !== null}
  primaryText="Revoke password"
>
  {#if pendingRevokeUser}
    <p>
      Are you sure you want to revoke the password for <strong>{pendingRevokeUser.username}</strong> and issue a single-use
      activation link?
    </p>
  {/if}
</ConfirmActionModal>

<ActivationLinkModal
  activationExpiresAt={revokedActivation?.activationExpiresAt ?? null}
  activationUrl={revokedActivation?.activationUrl ?? null}
  description="Copy, open, or scan this single-use activation link now so the user can set a new password."
  onClose={() => {
    revokedActivation = null;
  }}
  open={revokedActivation !== null}
  title={`Password revoked for "${revokedActivation?.username ?? ''}"`}
  username={revokedActivation?.username ?? ''}
/>
