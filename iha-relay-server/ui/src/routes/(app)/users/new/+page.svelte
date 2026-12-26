<script lang="ts">
  import { usersApi, type CreateUserResponse } from '#lib/api/route/users.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import { togglePrivilegeSelection } from '#lib/auth/privileges.ts';
  import { ensureSessionLoaded, hasResourceAccess, session } from '#lib/auth/session.svelte.ts';
  import ActivationLinkModal from '#lib/components/app/users/ActivationLinkModal.svelte';
  import PrivilegesMatrixTile from '#lib/components/app/users/PrivilegesMatrixTile.svelte';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import AuthFormTile from '#lib/components/auth/AuthFormTile.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { createForm } from '#lib/forms/create-form.svelte.ts';
  import { Button, Checkbox, InlineNotification, Stack, TextInput } from 'carbon-components-svelte';
  import { onMount } from 'svelte';

  let createdActivation = $state<CreateUserResponse | null>(null);
  let selectedPrivileges = $state<string[]>([]);

  const canWriteUsers = $derived(session.authenticated && hasResourceAccess('users', 'write'));

  const userForm = createForm({
    initialValues: {
      username: '',
      isActive: true
    },
    fallbackError: 'Failed to create user.',
    onSubmit: async (values) => {
      createdActivation = await usersApi.create({
        username: values.username.trim(),
        isActive: values.isActive,
        privileges: selectedPrivileges
      });
      userForm.reset({ username: '', isActive: true });
      selectedPrivileges = [];
    }
  });

  const permissionsResource = createAsyncResource({
    loader: async () => {
      const options = await usersApi.permissionOptions();
      selectedPrivileges = options.filter((perm) => perm.enabled).map((perm) => perm.name);
      return options;
    },
    requireAuth: true,
    fallbackError: 'Failed to load permission options.'
  });

  function togglePrivilege(name: string, checked: boolean): void {
    selectedPrivileges = togglePrivilegeSelection(selectedPrivileges, name, checked);
  }

  async function initPage(): Promise<void> {
    await ensureSessionLoaded();
    await permissionsResource.load();
  }

  onMount(() => {
    void initPage();
  });
</script>

<PageTitle title="Add user" />

<Stack gap={5}>
  <InlineNotification
    hideCloseButton
    kind="info"
    subtitle="No password is generated on the server. After creating the account, share the single-use activation link so the user can set their own password."
    title="Activation policy"
  />

  <Stack gap={3} orientation="horizontal">
    <Button href="/users" kind="ghost">&lt; Return</Button>
    <Button disabled={permissionsResource.loading || userForm.submitting} kind="secondary" on:click={initPage}>
      Refresh
    </Button>
  </Stack>

  <AsyncView data={permissionsResource.data} error={permissionsResource.error} loading={permissionsResource.loading}>
    {#snippet children(permissions)}
      <Stack gap={5}>
        <AuthFormTile
          error={userForm.formError}
          onSubmit={userForm.submit}
          subtitle="Username must be 3-20 lowercase alphanumeric characters."
          title="User details"
        >
          <TextInput
            bind:value={userForm.values.username}
            disabled={!canWriteUsers || userForm.submitting}
            id="username"
            labelText="Username / login"
            name="username"
            required
          />
          <Checkbox
            bind:checked={userForm.values.isActive}
            disabled={!canWriteUsers || userForm.submitting}
            id="isActive"
            labelText="Instant activate account"
            name="isActive"
          />
          <Button class="bx--btn--field" disabled={!canWriteUsers || userForm.submitting} type="submit">
            {userForm.submitting ? 'Creating...' : 'Add user'}
          </Button>
        </AuthFormTile>

        <PrivilegesMatrixTile
          activeLabel="Enabled"
          description="Selecting a WRITE privilege automatically implies its corresponding READ privilege on the server."
          disabled={!canWriteUsers || userForm.submitting}
          items={permissions}
          mode="toggle"
          onToggle={togglePrivilege}
          selected={selectedPrivileges}
          title="Privileges"
        />
      </Stack>
    {/snippet}
  </AsyncView>
</Stack>

<ActivationLinkModal
  activationExpiresAt={createdActivation?.activationExpiresAt ?? null}
  activationUrl={createdActivation?.activationUrl ?? null}
  description="Copy, open, or scan this single-use link to let the user set their password. It will not be shown again."
  onClose={() => {
    createdActivation = null;
  }}
  open={createdActivation !== null}
  title={`User "${createdActivation?.username ?? ''}" created`}
  username={createdActivation?.username ?? ''}
/>
