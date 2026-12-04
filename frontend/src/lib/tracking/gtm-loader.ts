import { ensureDataLayer, setConsentModeState } from "./data-layer";

const GTM_CONTAINER_REGEX = /^GTM-[A-Z0-9]{4,10}$/;
const GTM_SCRIPT_ATTR = "data-yemom-gtm-container";

export interface GtmLoadOptions {
  containerId: string;
  environmentId?: string | null;
  consentRequired?: boolean;
  consentGranted?: { analytics: boolean; marketing: boolean };
}

/**
 * Loads a GTM container script into document.head once, preventing duplicate
 * script tags, validating the container ID format to block XSS, and gating
 * optional tracking when consent is required and not yet granted.
 */
export function loadGtmContainer(options: GtmLoadOptions): boolean {
  if (typeof window === "undefined" || typeof document === "undefined") {
    return false;
  }

  const containerId = options.containerId.trim().toUpperCase();
  if (!GTM_CONTAINER_REGEX.test(containerId)) {
    return false;
  }

  const consentRequired = Boolean(options.consentRequired);
  const analytics = options.consentGranted?.analytics ?? false;
  const marketing = options.consentGranted?.marketing ?? false;

  setConsentModeState(consentRequired, { analytics, marketing });

  const dl = ensureDataLayer();

  if (consentRequired) {
    const defaultPayload = {
      analytics_storage: analytics ? "granted" : "denied",
      ad_storage: marketing ? "granted" : "denied",
      ad_user_data: marketing ? "granted" : "denied",
      ad_personalization: marketing ? "granted" : "denied",
    };
    dl.push(["consent", "default", defaultPayload]);

    // Strict privacy: do not inject external GTM script before at least one consent is granted
    if (!analytics && !marketing) {
      return false;
    }
  }

  // Prevent duplicate GTM script injection for the same container
  const existing = document.querySelector(
    `script[${GTM_SCRIPT_ATTR}="${containerId}"]`,
  );
  if (existing) {
    return true;
  }

  dl.push({
    "gtm.start": new Date().getTime(),
    event: "gtm.js",
  });

  const script = document.createElement("script");
  script.async = true;
  script.setAttribute(GTM_SCRIPT_ATTR, containerId);

  let src = `https://www.googletagmanager.com/gtm.js?id=${encodeURIComponent(containerId)}`;
  if (options.environmentId && /^env-[0-9]{1,6}$/.test(options.environmentId)) {
    src += `&gtm_preview=${encodeURIComponent(options.environmentId)}&gtm_cookies_win=x`;
  }
  script.src = src;

  document.head.appendChild(script);
  return true;
}
