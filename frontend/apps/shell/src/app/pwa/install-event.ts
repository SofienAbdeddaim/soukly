import { isHandheld } from './device';
import type { BeforeInstallPromptEvent } from './install-prompt';

/**
 * Chromium fires `beforeinstallprompt` once per page load, often before Angular has started (the
 * shell first reads the federation manifest). main.ts calls this first thing, so the event is
 * kept for InstallPrompt instead of being lost. On a computer the event is left alone, so the
 * browser keeps its own install button and Soukly shows no banner.
 */
let early: BeforeInstallPromptEvent | null = null;

export function captureInstallEvent(window: Window | null | undefined): void {
  if (!isHandheld(window?.navigator)) {
    return;
  }
  window?.addEventListener('beforeinstallprompt', (event) => {
    // Keeps the event for the banner's "Install" button instead of the browser's mini info bar.
    event.preventDefault();
    early = event as BeforeInstallPromptEvent;
  });
}

/** The event caught before Angular started, if any; given once. */
export function takeEarlyInstallEvent(): BeforeInstallPromptEvent | null {
  const event = early;
  early = null;
  return event;
}
