/** What kind of device and browser the page runs in, from what the browser says about itself. */

/** Built-in browser of the Facebook, Messenger or Instagram apps (their user agent says so). */
export function isInAppBrowser(navigator: Navigator): boolean {
  return /FBAN|FBAV|FB_IAB|FBIOS|Instagram/u.test(navigator.userAgent);
}

/**
 * A phone or tablet browser (User-Agent Client Hints when there are some, else the user agent).
 * Android tablets have "Android" without "Mobile" in their user agent, hence both words.
 */
export function isMobile(navigator: Navigator): boolean {
  const hints = (navigator as Navigator & { userAgentData?: { mobile?: boolean } }).userAgentData;
  return hints?.mobile === true || /Android|Mobi/u.test(navigator.userAgent);
}

/** iPhone, iPod, or iPad (which presents itself as a Mac with a touch screen since iPadOS 13). */
export function isIos(navigator: Navigator | undefined): boolean {
  if (!navigator) {
    return false;
  }
  return (
    /iPhone|iPad|iPod/u.test(navigator.userAgent) ||
    (/Macintosh/u.test(navigator.userAgent) && navigator.maxTouchPoints > 1)
  );
}

/**
 * Chrome on iPhone or iPad: its Share button is in the address bar at the top, not at the bottom
 * as in Safari. Its user agent says "CriOS".
 */
export function isIosChrome(navigator: Navigator | undefined): boolean {
  return !!navigator && isIos(navigator) && /CriOS/u.test(navigator.userAgent);
}

/**
 * A phone or a tablet, where installing Soukly on the home screen makes sense. Computers are left
 * out, even when their browser (desktop Chrome or Edge) could install the site.
 */
export function isHandheld(navigator: Navigator | undefined): boolean {
  return !!navigator && (isInAppBrowser(navigator) || isIos(navigator) || isMobile(navigator));
}
