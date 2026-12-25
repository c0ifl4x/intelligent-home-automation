<script lang="ts">
  import { settingsApi } from '#lib/api/route/settings.ts';
  import { createAsyncResource } from '#lib/async/resource.svelte.ts';
  import { hasResourceAccess, refreshSession, session } from '#lib/auth/session.svelte.ts';
  import AsyncView from '#lib/components/AsyncView.svelte';
  import AuthFormTile from '#lib/components/AuthFormTile.svelte';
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
    initialValues: {},
    fallbackError: 'Failed to update system settings.',
    onSubmit: async (values) => {
      savedNotice = null;
      await settingsApi.updateSystem(values);
      savedNotice = 'System settings updated.';
    }
  });

  const accountResource = createAsyncResource({
    loader: async () => {
      const data = await settingsApi.getAccount();
      accountForm.reset(data);
      return data;
    },
    requireAuth: true,
    fallbackError: 'Failed to load account settings.'
  });

  const systemResource = createAsyncResource({
    loader: async () => {
      const data = await settingsApi.getSystem();
      systemForm.reset(data);
      return data;
    },
    requireAuth: true,
    fallbackError: 'Failed to load system settings.'
  });

  const isBusy = $derived(
    accountResource.loading || systemResource.loading || accountForm.submitting || systemForm.submitting
  );

  async function reloadSettings(): Promise<void> {
    savedNotice = null;
    if (!session.loaded) {
      await refreshSession();
    }
    await accountResource.load();
    if (canReadSystem) {
      await systemResource.load();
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
        title="Saved"
        durationMs={4000}
        onDismiss={() => {
          savedNotice = null;
        }}
      />
    {/if}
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
        disabled={isBusy}
        id="omitDefaultPasswordCheck"
        labelText="Omit change default password page"
        name="omitDefaultPasswordCheck"
      />
      <Button class="bx--btn--field" disabled={isBusy} type="submit">
        {accountForm.submitting ? 'Saving...' : 'Update account settings'}
      </Button>
    </AuthFormTile>
  </AsyncView>

  {#if canReadSystem}
    <AsyncView data={systemResource.data} loading={systemResource.loading} error={systemResource.error}>
      <AuthFormTile
        title="System settings"
        subtitle="Global relay server configuration"
        error={systemForm.formError}
        onSubmit={systemForm.submit}
      >
        <Button class="bx--btn--field" disabled={isBusy || !canWriteSystem} type="submit">
          {systemForm.submitting ? 'Saving...' : 'Update system settings'}
        </Button>
      </AuthFormTile>
    </AsyncView>
  {/if}
</Stack>
