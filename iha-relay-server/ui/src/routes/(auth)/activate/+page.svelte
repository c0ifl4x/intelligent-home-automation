<script lang="ts">
  import { authApi } from '#lib/api/route/auth.ts';
  import { refreshSession, session, signOut } from '#lib/auth/session.svelte.ts';
  import AuthFormTile from '#lib/components/auth/AuthFormTile.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { createForm } from '#lib/forms/create-form.svelte.ts';
  import { extractAndClearHashToken } from '#lib/url/hash-token.ts';
  import { Button, InlineNotification, PasswordInput } from 'carbon-components-svelte';
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';

  let token = $state('');
  let tokenMissing = $state(false);
  let activatedClientOnly = $state(false);

  onMount(() => {
    token = extractAndClearHashToken();
    tokenMissing = token.length === 0;
  });

  const form = createForm({
    initialValues: {
      newPassword: '',
      repeatNewPassword: ''
    },
    fallbackError: 'Unable to activate account.',
    validate: (values) => {
      const errors: { newPassword?: string; repeatNewPassword?: string } = {};
      if (!values.newPassword) {
        errors.newPassword = 'Enter a new password.';
      }
      if (values.newPassword !== values.repeatNewPassword) {
        errors.repeatNewPassword = 'Passwords do not match.';
      }
      return errors;
    },
    onSubmit: async ({ newPassword, repeatNewPassword }) => {
      if (!token) {
        tokenMissing = true;
        form.setFieldError('newPassword', 'Missing activation token.');
        return;
      }
      activatedClientOnly = false;
      const response = await authApi.activate({ token, newPassword, repeatNewPassword });
      token = '';
      form.reset();
      await refreshSession();

      if (response.mustChangePassword) {
        await goto(resolve('/(auth)/change-password'), { replace: true });
        return;
      }
      if (!session.panelAccess) {
        await signOut();
        activatedClientOnly = true;
        return;
      }
      await goto(resolve('/(app)/(dashboard)'), { replace: true });
    }
  });
</script>

<PageTitle title="Activate account" />

<AuthFormTile
  error={form.formError}
  errorTitle="Activation failed"
  onSubmit={form.submit}
  subtitle="Set the initial password for your client account"
  title="IDS relay server"
>
  {#if activatedClientOnly}
    <InlineNotification
      hideCloseButton
      kind="success"
      subtitle="Your account is active for the client application only. Sign in inside the client app."
      title="Account activated"
    />
  {/if}
  {#if tokenMissing}
    <InlineNotification
      hideCloseButton
      kind="error"
      subtitle="Open the full activation link provided by an administrator."
      title="Missing token"
    />
  {/if}
  <PasswordInput
    autocomplete="new-password"
    bind:value={form.values.newPassword}
    disabled={form.submitting || tokenMissing}
    id="new-password"
    invalid={Boolean(form.errors.newPassword)}
    invalidText={form.errors.newPassword ?? ''}
    labelText="New password"
    name="newPassword"
    placeholder="Enter a new password"
    required
  />
  <PasswordInput
    autocomplete="new-password"
    bind:value={form.values.repeatNewPassword}
    disabled={form.submitting || tokenMissing}
    id="repeat-new-password"
    invalid={Boolean(form.errors.repeatNewPassword)}
    invalidText={form.errors.repeatNewPassword ?? ''}
    labelText="Repeat new password"
    name="repeatNewPassword"
    placeholder="Repeat your new password"
    required
  />
  <Button class="bx--btn--field" disabled={form.submitting || tokenMissing} type="submit">
    {form.submitting ? 'Activating...' : 'Activate account'}
  </Button>
</AuthFormTile>
