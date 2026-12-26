<script lang="ts">
  import { getVisibleNavItems, logoutAndRedirect, toNavHref } from '#lib/auth/guard.svelte.ts';
  import { session } from '#lib/auth/session.svelte.ts';
  import ServerFooter from '#lib/components/ServerFooter.svelte';
  import {
    Button,
    Column,
    Content,
    Grid,
    Header,
    HeaderAction,
    HeaderNav,
    HeaderNavItem,
    HeaderPanelLink,
    HeaderPanelLinks,
    HeaderUtilities,
    Modal,
    Row
  } from 'carbon-components-svelte';
  import Menu from 'carbon-icons-svelte/lib/Menu.svelte';
  import type { Snippet } from 'svelte';
  import { page } from '$app/state';

  let { children }: { children: Snippet } = $props();

  let isMenuOpen = $state(false);
  let isDesktopNav = $state(false);
  let isLogoutModalOpen = $state(false);
  let isLoggingOut = $state(false);
  const visibleNavItems = $derived(getVisibleNavItems(session.allowedPatterns));

  $effect(() => {
    const mq = window.matchMedia('(min-width: 66rem)');
    const sync = () => {
      isDesktopNav = mq.matches;
      if (mq.matches) {
        isMenuOpen = false;
      }
    };
    sync();
    mq.addEventListener('change', sync);
    return () => mq.removeEventListener('change', sync);
  });

  $effect(() => {
    void page.url.pathname;
    isMenuOpen = false;
  });

  function closeLogoutModal(): void {
    if (!isLoggingOut) {
      isLogoutModalOpen = false;
    }
  }

  async function confirmLogout(): Promise<void> {
    if (isLoggingOut) {
      return;
    }
    isLoggingOut = true;
    try {
      await logoutAndRedirect();
    } finally {
      isLoggingOut = false;
      isLogoutModalOpen = false;
    }
  }
</script>

<Header companyName="IDS" platformName="Relay server">
  <HeaderNav>
    {#each visibleNavItems as item (item.key)}
      <HeaderNavItem href={toNavHref(item)} text={item.label} isSelected={page.url.pathname === item.path} />
    {/each}
  </HeaderNav>
  <HeaderUtilities>
    <Button
      disabled={isLoggingOut}
      kind="ghost"
      on:click={() => {
        isLogoutModalOpen = true;
      }}
      size="small"
    >
      Logout
    </Button>
    {#if !isDesktopNav}
      <HeaderAction bind:isOpen={isMenuOpen} icon={Menu} closeIcon={Menu}>
        <HeaderPanelLinks>
          {#each visibleNavItems as item (item.key)}
            <HeaderPanelLink href={toNavHref(item)} on:click={() => (isMenuOpen = false)}>
              {item.label}
            </HeaderPanelLink>
          {/each}
        </HeaderPanelLinks>
      </HeaderAction>
    {/if}
  </HeaderUtilities>
</Header>

<Content class="bx--flex bx--flex-column">
  <Grid class="bx--flex-grow-1" fullWidth>
    <Row>
      <Column lg={16} md={8} sm={4}>
        {@render children()}
      </Column>
    </Row>
    <Row class="bx--row-padding">
      <Column lg={16} md={8} sm={4}>
        <ServerFooter />
      </Column>
    </Row>
  </Grid>
</Content>

<Modal
  danger
  modalHeading="Confirm logout"
  on:click:button--secondary={closeLogoutModal}
  on:close={closeLogoutModal}
  on:submit={confirmLogout}
  open={isLogoutModalOpen}
  primaryButtonDisabled={isLoggingOut}
  primaryButtonText={isLoggingOut ? 'Logging out...' : 'Logout'}
  secondaryButtonText="Cancel"
>
  <p>Are you sure you want to end the current session?</p>
</Modal>
