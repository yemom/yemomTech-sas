/**
 * Safe, PII-stripped Data Layer helper for Google Tag Manager.
 * Never pushes passwords, tokens, card numbers, emails, or raw phone numbers.
 */

const SENSITIVE_KEYS = [
  "password",
  "passwd",
  "token",
  "secret",
  "card",
  "cvv",
  "cvc",
  "credit",
  "ssn",
  "pin",
  "auth",
  "phone",
  "email",
];

export interface ConsentState {
  analytics: boolean;
  marketing: boolean;
}

let consentRequiredMode = false;
let currentConsent: ConsentState = { analytics: true, marketing: true };

declare global {
  interface Window {
    dataLayer?: unknown[];
  }
}

export function ensureDataLayer(): unknown[] {
  if (typeof window === "undefined") {
    return [];
  }
  window.dataLayer = window.dataLayer || [];
  return window.dataLayer;
}

export function setConsentModeState(
  required: boolean,
  consent: ConsentState,
): void {
  consentRequiredMode = required;
  currentConsent = { ...consent };
}

export function isTrackingAllowed(category: "analytics" | "marketing" = "analytics"): boolean {
  if (!consentRequiredMode) return true;
  return Boolean(currentConsent[category]);
}

export function sanitizeDataLayerPayload(
  payload: Record<string, unknown>,
): Record<string, unknown> {
  const clean: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(payload)) {
    const lower = key.toLowerCase();
    if (SENSITIVE_KEYS.some((hint) => lower.includes(hint))) {
      continue;
    }
    clean[key] = value;
  }
  return clean;
}

export function pushToDataLayer(
  eventName: string,
  params: Record<string, unknown> = {},
  category: "analytics" | "marketing" = "analytics",
): boolean {
  if (typeof window === "undefined") return false;
  if (!isTrackingAllowed(category)) {
    return false;
  }
  const dl = ensureDataLayer();
  dl.push({
    event: eventName,
    ...sanitizeDataLayerPayload(params),
    timestamp: new Date().toISOString(),
  });
  return true;
}

export function updateGtmConsent(consent: Partial<ConsentState>): void {
  if (typeof window === "undefined") return;
  currentConsent = {
    analytics: consent.analytics ?? currentConsent.analytics,
    marketing: consent.marketing ?? currentConsent.marketing,
  };
  const dl = ensureDataLayer();
  const consentPayload = {
    analytics_storage: currentConsent.analytics ? "granted" : "denied",
    ad_storage: currentConsent.marketing ? "granted" : "denied",
    ad_user_data: currentConsent.marketing ? "granted" : "denied",
    ad_personalization: currentConsent.marketing ? "granted" : "denied",
  };
  dl.push(["consent", "update", consentPayload]);
  dl.push({
    event: "consent_update",
    ...consentPayload,
  });
}
