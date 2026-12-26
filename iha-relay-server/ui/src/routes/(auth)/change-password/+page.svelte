<script lang="ts">
  import { isApiError } from '#lib/api/client.ts';
  import { authApi } from '#lib/api/route/auth.ts';
  import { refreshSession, session } from '#lib/auth/session.svelte.ts';
  import AuthFormTile from '#lib/components/auth/AuthFormTile.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { createForm } from '#lib/forms/create-form.svelte.ts';
  import { Button, Checkbox, Form, PasswordInput, Stack, Tile } from 'carbon-components-svelte';
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';

  const changeForm = createForm({
    initialValues: {
      currentPassword: '',
      newPassword: '',
      repeatNewPassword: ''
    },
    fallbackError: 'Unexpected error while changing password.',
    validate: (values) => {
      if (values.newPassword !== values.repeatNewPassword) {
        return { repeatNewPassword: 'Passwords do not match.' };
      }
      return {};
    },
    onSubmit: async (values) => {
      await authApi.changePassword(values);
      await refreshSession();
      await goto(resolve('/(app)/(dashboard)'), { replace: true });
    }
  });

  const skipForm = createForm({
    initialValues: {
      doNotCheck: false
    },
    fallbackError: 'Failed to save preference.',
    onSubmit: async ({ doNotCheck }) => {
      await authApi.keepDefaultPassword(doNotCheck);
      await refreshSession();
      await goto(resolve('/(app)/(dashboard)'), { replace: true });
    }
  });

  const activeError = $derived(changeForm.formError ?? skipForm.formError);
  const isBusy = $derived(changeForm.submitting || skipForm.submitting);

  onMount(async () => {
    if (!session.loaded) {
      await refreshSession();
    }
    if (!session.authenticated) {
      await goto(resolve('/(auth)/login'), { replace: true });
      return;
    }
    try {
      await authApi.passwordStatus();
    } catch (err) {
      if (isApiError(err, 401)) {
        await refreshSession();
        await goto(resolve('/(auth)/login'), { replace: true });
      }
    }
  });
</script>

<PageTitle title="Change password" />

<AuthFormTile
  error={activeError}
  onSubmit={changeForm.submit}
  subtitle="Update your account password before continuing"
  title="Change password"
>
  <PasswordInput
    autocomplete="current-password"
    bind:value={changeForm.values.currentPassword}
    id="currentPassword"
    invalid={Boolean(changeForm.errors.currentPassword)}
    invalidText={changeForm.errors.currentPassword ?? ''}
    labelText="Current password"
    name="currentPassword"
    placeholder="Enter current password"
    required
  />
  <PasswordInput
    autocomplete="new-password"
    bind:value={changeForm.values.newPassword}
    id="newPassword"
    invalid={Boolean(changeForm.errors.newPassword)}
    invalidText={changeForm.errors.newPassword ?? ''}
    labelText="New password"
    name="newPassword"
    placeholder="Enter new password"
    required
  />
  <PasswordInput
    autocomplete="new-password"
    bind:value={changeForm.values.repeatNewPassword}
    id="repeatNewPassword"
    invalid={Boolean(changeForm.errors.repeatNewPassword)}
    invalidText={changeForm.errors.repeatNewPassword ?? ''}
    labelText="Repeat new password"
    name="repeatNewPassword"
    placeholder="Repeat new password"
    required
  />
  <Button class="bx--btn--field" disabled={isBusy} type="submit">
    {changeForm.submitting ? 'Saving...' : 'Change'}
  </Button>
</AuthFormTile>

<Tile>
  <Form on:submit={skipForm.submit}>
    <Stack gap={4}>
      <Checkbox
        bind:checked={skipForm.values.doNotCheck}
        id="doNotCheck"
        labelText="Do not check again"
        name="doNotCheck"
      />
      <Button class="bx--btn--field" disabled={isBusy} kind="secondary" type="submit">
        {skipForm.submitting ? 'Saving...' : 'Skip (keep default)'}
      </Button>
    </Stack>
  </Form>
</Tile>
