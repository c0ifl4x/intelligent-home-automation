<script lang="ts">
  import { authApi } from '#lib/api/route/auth.ts';
  import { refreshSession } from '#lib/auth/session.svelte.ts';
  import AuthFormTile from '#lib/components/auth/AuthFormTile.svelte';
  import PageTitle from '#lib/components/PageTitle.svelte';
  import { createForm } from '#lib/forms/create-form.svelte.ts';
  import { Button, PasswordInput, TextInput } from 'carbon-components-svelte';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';

  const form = createForm({
    initialValues: {
      username: '',
      password: ''
    },
    fallbackError: 'Unexpected network error.',
    onSubmit: async ({ username, password }) => {
      const response = await authApi.login(username.trim(), password);
      await refreshSession();
      await goto(resolve(response.mustChangePassword ? '/(auth)/change-password' : '/(app)/(dashboard)'), {
        replace: true
      });
    }
  });
</script>

<PageTitle title="Login" />

<AuthFormTile
  error={form.formError}
  errorTitle="Sign-in failed"
  onSubmit={form.submit}
  subtitle="Sign in to access the relay control panel"
  title="IDS relay server"
>
  <TextInput
    autocomplete="username"
    bind:value={form.values.username}
    id="username"
    invalid={Boolean(form.errors.username)}
    invalidText={form.errors.username ?? ''}
    labelText="Username/login"
    name="username"
    placeholder="Enter your username"
    required
  />
  <PasswordInput
    autocomplete="current-password"
    bind:value={form.values.password}
    id="password"
    invalid={Boolean(form.errors.password)}
    invalidText={form.errors.password ?? ''}
    labelText="Password"
    name="password"
    placeholder="Enter your password"
    required
  />
  <Button class="bx--btn--field" disabled={form.submitting} type="submit">
    {form.submitting ? 'Signing in...' : 'Login'}
  </Button>
</AuthFormTile>
