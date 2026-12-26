<script lang="ts">
  import { Button, Modal, Stack, TextInput } from 'carbon-components-svelte';
  import QRCodeStyling from 'qr-code-styling';

  interface Props {
    open: boolean;
    username: string;
    activationUrl: string | null;
    activationExpiresAt?: string | null;
    title?: string;
    description?: string;
    onClose: () => void;
  }

  let {
    open,
    username,
    activationUrl,
    activationExpiresAt = null,
    title = 'Activation link',
    description = 'Copy or scan this single-use link now. It will not be displayed again.',
    onClose
  }: Props = $props();

  let copied = $state(false);
  let qrUrl = $state<string | null>(null);

  function resolveActivationHref(url: string): string {
    if (url.startsWith('http://') || url.startsWith('https://')) {
      return url;
    }
    const normalizedPath = `/${url.replace(/^\/+/, '')}`;
    if (typeof window === 'undefined') {
      return normalizedPath;
    }
    return `${window.location.origin}${normalizedPath}`;
  }

  function resolveTextColor(): string {
    if (typeof document === 'undefined') {
      return '#161616';
    }
    const styles = getComputedStyle(document.body);
    const carbonColor =
      styles.getPropertyValue('--cds-text-primary').trim() || styles.getPropertyValue('--bx--text-primary').trim();
    return carbonColor || styles.color || '#161616';
  }

  $effect(() => {
    copied = false;

    if (!open || !activationUrl) {
      qrUrl = null;
      return;
    }

    let cancelled = false;
    const fgColor = resolveTextColor();
    const fullUrl = resolveActivationHref(activationUrl);

    const qr = new QRCodeStyling({
      width: 256,
      height: 256,
      type: 'svg',
      data: fullUrl,
      margin: 6,
      dotsOptions: {
        type: 'square',
        color: fgColor
      },
      cornersSquareOptions: {
        type: 'square',
        color: fgColor
      },
      cornersDotOptions: {
        type: 'square',
        color: fgColor
      },
      backgroundOptions: {
        color: 'transparent'
      }
    });

    void qr.getRawData('svg').then(async (raw) => {
      if (cancelled || !raw) {
        return;
      }

      const svg = raw instanceof Blob ? await raw.text() : String(raw);
      if (cancelled) {
        return;
      }
      qrUrl = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
    });

    return () => {
      cancelled = true;
      qrUrl = null;
    };
  });

  async function copyLink(): Promise<void> {
    if (!activationUrl) {
      return;
    }
    await navigator.clipboard.writeText(resolveActivationHref(activationUrl));
    copied = true;
  }
</script>

<Modal
  modalHeading={title}
  on:click:button--primary={onClose}
  on:close={onClose}
  open={open && activationUrl !== null}
  passiveModal={false}
  primaryButtonText="I have copied the link"
  size="sm"
>
  {#if activationUrl}
    <Stack gap={5}>
      <p>{description}</p>
      <TextInput id="activation-username" labelText="Username" readonly value={username} />
      <Stack gap={3}>
        <TextInput
          id="activation-url"
          labelText="Activation URL"
          readonly
          value={resolveActivationHref(activationUrl)}
        />
        <Stack gap={2} orientation="horizontal">
          <Button kind="secondary" size="small" on:click={copyLink}>
            {copied ? 'Copied!' : 'Copy link'}
          </Button>
          <Button
            href={resolveActivationHref(activationUrl)}
            kind="ghost"
            rel="noopener noreferrer"
            size="small"
            target="_blank"
          >
            Open link
          </Button>
        </Stack>
      </Stack>
      {#if activationExpiresAt}
        <p class="bx--type-helper-text">Expires at: {new Date(activationExpiresAt).toLocaleString()}</p>
      {/if}
      {#if qrUrl}
        <Stack gap={2}>
          <span class="bx--label">Scan activation link (QR)</span>
          <img alt={`QR code for ${username} activation link`} height="256" src={qrUrl} width="256" />
        </Stack>
      {/if}
    </Stack>
  {/if}
</Modal>
