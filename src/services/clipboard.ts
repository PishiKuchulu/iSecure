/**
 * Clipboard handling for secrets (P-04 fix).
 *
 * The auto-clear timer lives at module level, not inside a React
 * component, so navigating away from the view that copied a secret no
 * longer cancels the clear. Clearing is also conditional: if the
 * clipboard no longer holds the value this app copied (the user has
 * copied something else since), it is left untouched instead of being
 * clobbered. Copy failures are reported to the caller (the returned
 * promise resolves false) instead of being silently swallowed while
 * the UI claims success.
 *
 * Writes go through a fallback chain. The Web Clipboard API is the
 * first try, but it is absent or rejects in some Android WebViews
 * (notably when the page is not treated as a secure context) — that
 * is exactly the "copy button does nothing" failure reported on
 * device in 2.0.7. Fallbacks, in order: the native Capacitor
 * Clipboard plugin (works through the native bridge, independent of
 * the WebView's clipboard API), then the legacy execCommand('copy')
 * textarea trick (still functional in WebView when called from a
 * user gesture).
 */

import { Clipboard } from '@capacitor/clipboard';

let clearTimer: ReturnType<typeof setTimeout> | null = null;
let lastCopiedValue: string | null = null;

function cancelPendingClear(): void {
  if (clearTimer) {
    clearTimeout(clearTimer);
    clearTimer = null;
  }
}

async function writeClipboard(text: string): Promise<boolean> {
  // 1. Web Clipboard API.
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // Fall through to the native plugin.
  }

  // 2. Native Capacitor Clipboard plugin.
  try {
    await Clipboard.write({ string: text });
    return true;
  } catch {
    // Fall through to the legacy fallback.
  }

  // 3. Legacy execCommand fallback (must run inside the tap gesture).
  try {
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.position = 'fixed';
    ta.style.top = '0';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    ta.setSelectionRange(0, text.length);
    const ok = document.execCommand('copy');
    document.body.removeChild(ta);
    return ok;
  } catch {
    return false;
  }
}

/**
 * Clears the clipboard, but only when it still contains the last value
 * copied through this service. When the clipboard cannot be read
 * (permission denied), it falls back to clearing unconditionally —
 * leaving a known secret in place is worse than the small chance of
 * erasing something copied in the meantime.
 */
export async function clearClipboardIfOurs(): Promise<void> {
  cancelPendingClear();
  const ours = lastCopiedValue;
  lastCopiedValue = null;
  if (ours === null) return;

  try {
    if (navigator.clipboard?.readText) {
      try {
        const current = await navigator.clipboard.readText();
        if (current !== ours) return; // User copied something else; keep it.
      } catch {
        // Unreadable clipboard: fall through and clear anyway.
      }
    }
    await writeClipboard('');
  } catch {
    // Clipboard unavailable; nothing more can be done.
  }
}

/**
 * Copies `text` and schedules its removal after `clearAfterSeconds`
 * (no removal when <= 0). Resolves true only when the write actually
 * succeeded, so callers can show an honest copied/failed state.
 */
export async function copyTextWithAutoClear(text: string, clearAfterSeconds: number): Promise<boolean> {
  const ok = await writeClipboard(text);
  if (!ok) return false;
  lastCopiedValue = text;
  cancelPendingClear();
  if (clearAfterSeconds > 0) {
    clearTimer = setTimeout(() => {
      void clearClipboardIfOurs();
    }, clearAfterSeconds * 1000);
  }
  return true;
}
