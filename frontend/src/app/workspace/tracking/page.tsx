"use client";

import { useState } from "react";
import { WorkspaceShell } from "@/components/workspace-shell";
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorCallout,
  Input,
  PageLoader,
  Select,
} from "@/components/ui";
import {
  useDeleteTrackingConfig,
  useTrackingConfigs,
  useTrackingSnippets,
  useUpsertTrackingConfig,
  useVerifyTrackingConfig,
  useWebsites,
} from "@/lib/api/hooks";
import { can } from "@/lib/api/permissions";
import type { TrackingConfig } from "@/lib/api/types";
import { useAuth } from "@/lib/auth/auth-context";
import {
  ensureDataLayer,
  pushToDataLayer,
  updateGtmConsent,
} from "@/lib/tracking/data-layer";
import { loadGtmContainer } from "@/lib/tracking/gtm-loader";

export default function TrackingPage() {
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId;
  const canManage = currentOrg ? can(currentOrg.role, "TRACKING_MANAGE") : false;

  const configsQuery = useTrackingConfigs(orgId);
  const websitesQuery = useWebsites(orgId ?? null, 0, 50);
  const upsertMutation = useUpsertTrackingConfig(orgId ?? "");
  const deleteMutation = useDeleteTrackingConfig(orgId ?? "");
  const verifyMutation = useVerifyTrackingConfig(orgId ?? "");

  const [selectedConfigId, setSelectedConfigId] = useState<string | null>(null);
  const snippetsQuery = useTrackingSnippets(orgId, selectedConfigId ?? undefined);

  const [websiteId, setWebsiteId] = useState<string>("");
  const [containerId, setContainerId] = useState("");
  const [environmentId, setEnvironmentId] = useState("");
  const [authToken, setAuthToken] = useState("");
  const [consentRequired, setConsentRequired] = useState(true);
  const [analyticsConsent, setAnalyticsConsent] = useState(true);
  const [marketingConsent, setMarketingConsent] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [verifyMessage, setVerifyMessage] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const [dataLayerSnapshot, setDataLayerSnapshot] = useState<unknown[]>([]);

  const configs = configsQuery.data?.content ?? [];
  const websites = websitesQuery.data?.content ?? [];

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);
    try {
      const saved = await upsertMutation.mutateAsync({
        websiteId: websiteId || null,
        containerId: containerId.trim().toUpperCase(),
        environmentId: environmentId.trim() || null,
        authToken: authToken.trim() || null,
        consentRequired,
        consentConfiguration: {
          analytics: analyticsConsent,
          marketing: marketingConsent,
        },
        enabled: true,
      });
      setSelectedConfigId(saved.id);
      setContainerId("");
      setEnvironmentId("");
      setAuthToken("");
    } catch (err) {
      setFormError(
        err instanceof Error ? err.message : "Failed to save GTM configuration",
      );
    }
  };

  const handleVerify = async (configId: string) => {
    setVerifyMessage(null);
    try {
      const res = await verifyMutation.mutateAsync(configId);
      setVerifyMessage(`${res.installationStatus}: ${res.message}`);
    } catch (err) {
      setVerifyMessage(
        err instanceof Error ? err.message : "Verification failed",
      );
    }
  };

  const handleCopy = async (key: string, text: string) => {
    await navigator.clipboard.writeText(text);
    setCopiedKey(key);
    setTimeout(() => setCopiedKey(null), 2000);
  };

  const handleTestDataLayer = (config: TrackingConfig) => {
    loadGtmContainer({
      containerId: config.containerId,
      environmentId: config.environmentId,
      consentRequired: config.consentRequired,
      consentGranted: {
        analytics: config.consentConfiguration?.analytics ?? true,
        marketing: config.consentConfiguration?.marketing ?? false,
      },
    });
    pushToDataLayer("yemom_preview_ping", {
      website_domain: config.websiteDomain ?? "workspace",
      gtm_container: config.containerId,
    });
    setDataLayerSnapshot([...ensureDataLayer()]);
  };

  return (
    <WorkspaceShell>
      <div className="mb-6">
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">
          Google Tag Manager &amp; Tracking
        </h1>
        <p className="mt-1 text-sm text-slate-500">
          Configure GTM containers, consent-aware dataLayer initialization, and
          verify live website installation.
        </p>
      </div>

      {verifyMessage && (
        <div className="mb-6 rounded-lg border border-teal-200 bg-teal-50 px-4 py-3 text-sm text-teal-900">
          {verifyMessage}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-3">
        <Card className="lg:col-span-1">
          <h2 className="mb-4 text-base font-semibold text-slate-900">
            Configure GTM Container
          </h2>
          {!canManage ? (
            <p className="text-sm text-slate-500">
              Only Owners, Admins, and Marketing Managers can modify tracking
              configurations.
            </p>
          ) : (
            <form onSubmit={handleSave} className="space-y-4">
              {formError && <ErrorCallout message={formError} />}

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700">
                  Website (optional)
                </label>
                <Select
                  value={websiteId}
                  onChange={(e) => setWebsiteId(e.target.value)}
                >
                  <option value="">Organization-wide default</option>
                  {websites.map((w) => (
                    <option key={w.id} value={w.id}>
                      {w.name} ({w.domain})
                    </option>
                  ))}
                </Select>
              </div>

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700">
                  GTM Container ID *
                </label>
                <Input
                  value={containerId}
                  onChange={(e) => setContainerId(e.target.value)}
                  placeholder="GTM-XXXXXXX"
                  required
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="mb-1 block text-xs font-medium text-slate-700">
                    Preview Env (optional)
                  </label>
                  <Input
                    value={environmentId}
                    onChange={(e) => setEnvironmentId(e.target.value)}
                    placeholder="env-2"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-xs font-medium text-slate-700">
                    Auth Token (optional)
                  </label>
                  <Input
                    type="password"
                    value={authToken}
                    onChange={(e) => setAuthToken(e.target.value)}
                    placeholder="Encrypted at rest"
                  />
                </div>
              </div>

              <div className="space-y-2 rounded-lg border border-slate-200 bg-slate-50 p-3">
                <label className="flex items-center gap-2 text-sm font-medium text-slate-800">
                  <input
                    type="checkbox"
                    checked={consentRequired}
                    onChange={(e) => setConsentRequired(e.target.checked)}
                  />
                  Consent Mode v2 (consent-aware loading)
                </label>
                {consentRequired && (
                  <div className="ml-5 space-y-1.5 text-xs text-slate-600">
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={analyticsConsent}
                        onChange={(e) => setAnalyticsConsent(e.target.checked)}
                      />
                      Default Analytics Storage Granted
                    </label>
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={marketingConsent}
                        onChange={(e) => setMarketingConsent(e.target.checked)}
                      />
                      Default Ad / Marketing Storage Granted
                    </label>
                  </div>
                )}
              </div>

              <Button
                type="submit"
                className="w-full"
                disabled={upsertMutation.isPending}
              >
                {upsertMutation.isPending ? "Saving…" : "Save GTM Configuration"}
              </Button>
            </form>
          )}
        </Card>

        <div className="space-y-6 lg:col-span-2">
          <Card>
            <h2 className="mb-4 text-base font-semibold text-slate-900">
              Configured GTM Containers
            </h2>
            {configsQuery.isLoading ? (
              <PageLoader label="Loading GTM configurations…" />
            ) : configs.length === 0 ? (
              <EmptyState
                title="No GTM containers configured"
                description="Add a GTM-XXXXXXX container ID to generate installation snippets and track conversions."
              />
            ) : (
              <div className="divide-y divide-slate-100">
                {configs.map((cfg) => (
                  <div
                    key={cfg.id}
                    className="flex flex-wrap items-center justify-between gap-4 py-3"
                  >
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-sm font-semibold text-slate-900">
                          {cfg.containerId}
                        </span>
                        <Badge status={cfg.installationStatus}>
                          {cfg.installationStatus}
                        </Badge>
                        {cfg.consentRequired && (
                          <Badge status="ACTIVE">Consent Mode</Badge>
                        )}
                      </div>
                      <p className="mt-0.5 text-xs text-slate-500">
                        {cfg.websiteDomain
                          ? `${cfg.websiteName} (${cfg.websiteDomain})`
                          : "Organization-wide default"}
                        {cfg.environmentId ? ` · Env: ${cfg.environmentId}` : ""}
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-2">
                      <Button
                        variant="secondary"
                        onClick={() => setSelectedConfigId(cfg.id)}
                      >
                        Snippets
                      </Button>
                      <Button
                        variant="secondary"
                        onClick={() => handleTestDataLayer(cfg)}
                      >
                        Preview DataLayer
                      </Button>
                      {canManage && cfg.websiteId && (
                        <Button
                          onClick={() => handleVerify(cfg.id)}
                          disabled={verifyMutation.isPending}
                        >
                          Verify Live
                        </Button>
                      )}
                      {canManage && (
                        <Button
                          variant="danger"
                          onClick={() => deleteMutation.mutate(cfg.id)}
                        >
                          Remove
                        </Button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>

          {selectedConfigId && snippetsQuery.data && (
            <Card className="space-y-4">
              <h2 className="text-base font-semibold text-slate-900">
                Installation Snippets ({snippetsQuery.data.containerId})
              </h2>
              <div>
                <div className="mb-1 flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-700">
                    1. Paste inside &lt;head&gt;
                  </span>
                  <Button
                    variant="secondary"
                    onClick={() =>
                      handleCopy("head", snippetsQuery.data!.headSnippet)
                    }
                  >
                    {copiedKey === "head" ? "Copied" : "Copy"}
                  </Button>
                </div>
                <pre className="overflow-x-auto rounded-lg bg-slate-900 p-3 text-xs text-slate-100">
                  {snippetsQuery.data.headSnippet}
                </pre>
              </div>

              <div>
                <div className="mb-1 flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-700">
                    2. Paste immediately after opening &lt;body&gt;
                  </span>
                  <Button
                    variant="secondary"
                    onClick={() =>
                      handleCopy("body", snippetsQuery.data!.bodySnippet)
                    }
                  >
                    {copiedKey === "body" ? "Copied" : "Copy"}
                  </Button>
                </div>
                <pre className="overflow-x-auto rounded-lg bg-slate-900 p-3 text-xs text-slate-100">
                  {snippetsQuery.data.bodySnippet}
                </pre>
              </div>
            </Card>
          )}

          {dataLayerSnapshot.length > 0 && (
            <Card className="space-y-3">
              <h2 className="text-base font-semibold text-slate-900">
                Browser DataLayer Debug Inspector
              </h2>
              <div className="flex flex-wrap gap-2">
                <Button
                  variant="secondary"
                  onClick={() => {
                    updateGtmConsent({ analytics: true, marketing: true });
                    setDataLayerSnapshot([...ensureDataLayer()]);
                  }}
                >
                  Grant All Consent
                </Button>
                <Button
                  variant="secondary"
                  onClick={() => {
                    updateGtmConsent({ analytics: false, marketing: false });
                    setDataLayerSnapshot([...ensureDataLayer()]);
                  }}
                >
                  Revoke Consent
                </Button>
              </div>
              <pre className="max-h-60 overflow-auto rounded-lg bg-slate-900 p-3 text-xs text-emerald-300">
                {JSON.stringify(dataLayerSnapshot, null, 2)}
              </pre>
            </Card>
          )}
        </div>
      </div>
    </WorkspaceShell>
  );
}
