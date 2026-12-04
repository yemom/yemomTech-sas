import { beforeEach, describe, expect, it } from "vitest";
import {
  ensureDataLayer,
  pushToDataLayer,
  updateGtmConsent,
} from "./data-layer";
import { loadGtmContainer } from "./gtm-loader";

describe("GTM Loader & Consent-Aware DataLayer", () => {
  beforeEach(() => {
    document.head.innerHTML = "";
    window.dataLayer = [];
  });

  it("rejects malformed or XSS container IDs", () => {
    expect(loadGtmContainer({ containerId: "GTM-ABC';alert(1)" })).toBe(false);
    expect(loadGtmContainer({ containerId: "UA-12345-1" })).toBe(false);
    expect(document.head.querySelectorAll("script").length).toBe(0);
  });

  it("does not load GTM script before required consent is granted", () => {
    const loaded = loadGtmContainer({
      containerId: "GTM-TEST123",
      consentRequired: true,
      consentGranted: { analytics: false, marketing: false },
    });
    expect(loaded).toBe(false);
    expect(document.head.querySelectorAll("script").length).toBe(0);
    expect(pushToDataLayer("page_view", { path: "/home" })).toBe(false);
  });

  it("loads GTM script once when consent is granted and prevents duplicates", () => {
    expect(
      loadGtmContainer({
        containerId: "GTM-TEST123",
        consentRequired: true,
        consentGranted: { analytics: true, marketing: false },
      }),
    ).toBe(true);

    expect(
      loadGtmContainer({
        containerId: "GTM-TEST123",
        consentRequired: true,
        consentGranted: { analytics: true, marketing: false },
      }),
    ).toBe(true);

    const scripts = document.head.querySelectorAll(
      'script[data-yemom-gtm-container="GTM-TEST123"]',
    );
    expect(scripts.length).toBe(1);
  });

  it("strips PII from dataLayer and respects consent withdrawal", () => {
    loadGtmContainer({
      containerId: "GTM-TEST123",
      consentRequired: true,
      consentGranted: { analytics: true, marketing: false },
    });

    expect(
      pushToDataLayer("form_submit", {
        formName: "contact",
        email: "user@example.et",
        phoneNumber: "+251911223344",
        password: "secret",
        cardNumber: "4111",
      }),
    ).toBe(true);

    const dl = ensureDataLayer();
    const pushed = dl[dl.length - 1] as Record<string, unknown>;
    expect(pushed.formName).toBe("contact");
    expect(pushed.email).toBeUndefined();
    expect(pushed.phoneNumber).toBeUndefined();
    expect(pushed.password).toBeUndefined();
    expect(pushed.cardNumber).toBeUndefined();

    // Withdraw consent -> subsequent events must be blocked
    updateGtmConsent({ analytics: false, marketing: false });
    expect(pushToDataLayer("click_cta", { button: "buy" })).toBe(false);
  });
});
