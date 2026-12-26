<script lang="ts">
  import { settingsApi } from '#lib/api/route/settings.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import { hasResourceAccess, refreshSession, session } from '#lib/auth/session.svelte.ts';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import AuthFormTile from '#lib/components/auth/AuthFormTile.svelte';
  import AutoDismissNotification from '#lib/components/AutoDismissNotification.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { createForm } from '#lib/forms/create-form.svelte.ts';
  import { Button, Checkbox, Stack } from 'carbon-components-svelte';
  import { onMount } from 'svelte';

  let savedNotice = $state<string | null>(null);

  const canReadSystem = $derived(session.authenticated && hasResourceAccess('system_settings', 'read'));
  const canWriteSystem = $derived(session.authenticated && hasResourceAccess('system_settings', 'write'));

  const accountForm = createForm({
    initialValues: {
      omitDefaultPasswordCheck: false
    },
    fallbackError: 'Failed to update account settings.',
    onSubmit: async (values) => {
      savedNotice = null;
      await settingsApi.updateAccount(values);
      savedNotice = 'Account settings updated.';
    }
  });

  const systemForm = createForm({
    initialValues: {} as Record<string, never>,
    fallbackError: 'Failed to update system settings.',
    onSubmit: async (values) => {
      savedNotice = null;
      await settingsApi.updateSystem(values);
      savedNotice = 'System settings updated.';
    }
  });

  const accountResource = createAsyncResource({
    loader: async () => await settingsApi.getAccount(),
    requireAuth: true,
    fallbackError: 'Failed to load account settings.'
  });

  const systemResource = createAsyncResource({
    loader: async () => await settingsApi.getSystem(),
    requireAuth: true,
    fallbackError: 'Failed to load system settings.'
  });

  const isAccountBusy = $derived(accountResource.loading || accountForm.submitting);
  const isSystemBusy = $derived(systemResource.loading || systemForm.submitting);

  async function reloadSettings(): Promise<void> {
    savedNotice = null;
    if (!session.loaded) {
      await refreshSession();
    }
    const accountData = await accountResource.load();
    if (accountData) {
      accountForm.reset(accountData);
    }
    if (canReadSystem) {
      const systemData = await systemResource.load();
      if (systemData) {
        systemForm.reset(systemData);
      }
    }
  }

  onMount(() => {
    void reloadSettings();
  });
</script>

<PageTitle title="Settings" />

<Stack gap={5}>
  <Stack gap={3}>
    {#if savedNotice}
      <AutoDismissNotification
        message={savedNotice}
        onDismiss={() => {
          savedNotice = null;
        }}
        title="Saved"
      />
    {/if}
  </Stack>

  <Stack gap={3} orientation="horizontal">
    <Button disabled={isAccountBusy || (canReadSystem && isSystemBusy)} kind="secondary" on:click={reloadSettings}
      >Refresh</Button
    >
  </Stack>

  <AsyncView data={accountResource.data} error={accountResource.error} loading={accountResource.loading}>
    <AuthFormTile
      error={accountForm.formError}
      onSubmit={accountForm.submit}
      subtitle="Manage preferences for your current account"
      title="Account settings"
    >
      <Checkbox
        bind:checked={accountForm.values.omitDefaultPasswordCheck}
        disabled={isAccountBusy}
        id="omitDefaultPasswordCheck"
        labelText="Omit change default password page"
        name="omitDefaultPasswordCheck"
      />
      <Button class="bx--btn--field" disabled={isAccountBusy} type="submit">
        {accountForm.submitting ? 'Saving...' : 'Update account settings'}
      </Button>
    </AuthFormTile>
  </AsyncView>

  {#if canReadSystem}
    <AsyncView data={systemResource.data} error={systemResource.error} loading={systemResource.loading}>
      <AuthFormTile
        error={systemForm.formError}
        onSubmit={systemForm.submit}
        subtitle="Global relay server configuration"
        title="System settings"
      >
        <Button class="bx--btn--field" disabled={isSystemBusy || !canWriteSystem} type="submit">
          {systemForm.submitting ? 'Saving...' : 'Update system settings'}
        </Button>
      </AuthFormTile>
    </AsyncView>
  {/if}
</Stack>
