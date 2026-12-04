"use client";

import Link from "next/link";
import {
  Badge,
  Card,
  EmptyState,
  ErrorCallout,
  LinkButton,
  PageLoader,
} from "@/components/ui";
import { errorMessage } from "@/lib/api/client";
import { useWordPressConnections } from "@/lib/api/hooks";
import { can } from "@/lib/api/permissions";
import { useAuth } from "@/lib/auth/auth-context";
import type { CmsConnectionStatus } from "@/lib/api/types";

function recoveryHint(status: CmsConnectionStatus): string | null {
  switch (status) {
    case "INVALID_CREDENTIALS":
      return "Application Password or user permissions failed. Reconnect or generate a new WordPress Application Password.";
    case "UNREACHABLE":
      return "WordPress site could not be reached. Verify DNS, TLS certificate, and firewall rules.";
    case "ERROR":
      return "The WordPress REST API returned an unexpected error. Validate the connection to inspect the latest status.";
    case "DISCONNECTED":
      return "Connection is disconnected. Reconnect with an Application Password to resume content management.";
    default:
      return null;
  }
}

export function WordPressDashboardView() {
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? null;
  const connections = useWordPressConnections(orgId);
  const mayManage = currentOrg ? can(currentOrg.role, "CMS_MANAGE") : false;

  if (!currentOrg) return <PageLoader label="Select a workspace…" />;
  if (connections.isPending) return <PageLoader label="Loading CMS connections…" />;

  const items = connections.data ?? [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">CMS Integrations</h1>
          <p className="mt-1 text-sm text-slate-500">
            Connect client WordPress websites via Application Passwords to manage posts, pages,
            drafts, and publishing.
          </p>
        </div>
        {mayManage && (
          <LinkButton href="/workspace/cms/wordpress/connect">Connect WordPress</LinkButton>
        )}
      </div>

      {connections.error ? <ErrorCallout message={errorMessage(connections.error)} /> : null}

      {items.length === 0 ? (
        <EmptyState
          title="No WordPress sites connected"
          description={
            mayManage
              ? "Connect a WordPress website using a WordPress Application Password to manage posts and pages directly from YemomBizGrow."
              : "No WordPress websites have been connected to this workspace yet."
          }
          action={
            mayManage ? (
              <LinkButton href="/workspace/cms/wordpress/connect">Connect WordPress</LinkButton>
            ) : undefined
          }
        />
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {items.map((conn) => {
            const hint = recoveryHint(conn.connectionStatus);
            const isConnected = conn.connectionStatus === "CONNECTED";
            return (
              <Card key={conn.id} className="flex flex-col justify-between gap-4">
                <div className="space-y-3">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <Link
                        href={`/workspace/cms/wordpress/${conn.id}`}
                        className="block truncate text-base font-semibold text-slate-900 hover:text-teal-700 hover:underline"
                      >
                        {conn.siteName}
                      </Link>
                      <a
                        href={conn.siteUrl}
                        target="_blank"
                        rel="noreferrer noopener"
                        className="block truncate text-xs text-slate-500 hover:underline"
                      >
                        {conn.siteUrl}
                      </a>
                    </div>
                    <Badge status={conn.connectionStatus} />
                  </div>

                  <dl className="grid grid-cols-2 gap-2 text-xs text-slate-600">
                    <div>
                      <dt className="text-slate-400">Username</dt>
                      <dd className="font-medium text-slate-800">{conn.username}</dd>
                    </div>
                    <div>
                      <dt className="text-slate-400">Last validated</dt>
                      <dd className="font-medium text-slate-800">
                        {conn.lastValidatedAt
                          ? new Intl.DateTimeFormat("en-GB", {
                              dateStyle: "short",
                              timeStyle: "short",
                            }).format(new Date(conn.lastValidatedAt))
                          : "—"}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-slate-400">Last synced</dt>
                      <dd className="font-medium text-slate-800">
                        {conn.lastSyncedAt
                          ? new Intl.DateTimeFormat("en-GB", {
                              dateStyle: "short",
                              timeStyle: "short",
                            }).format(new Date(conn.lastSyncedAt))
                          : "Not synced yet"}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-slate-400">Provider</dt>
                      <dd className="font-medium text-slate-800">{conn.provider}</dd>
                    </div>
                  </dl>

                  {hint && (
                    <div className="rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800 ring-1 ring-inset ring-amber-200">
                      <p className="font-medium">{conn.lastErrorMessage || hint}</p>
                      {conn.lastErrorMessage && <p className="mt-1 text-amber-700">{hint}</p>}
                    </div>
                  )}
                </div>

                <div className="flex flex-wrap items-center gap-2 border-t border-slate-100 pt-3">
                  <LinkButton
                    href={`/workspace/cms/wordpress/${conn.id}`}
                    variant="secondary"
                  >
                    Manage
                  </LinkButton>
                  {isConnected && (
                    <>
                      <LinkButton
                        href={`/workspace/cms/wordpress/${conn.id}/posts`}
                        variant="ghost"
                      >
                        Posts
                      </LinkButton>
                      <LinkButton
                        href={`/workspace/cms/wordpress/${conn.id}/pages`}
                        variant="ghost"
                      >
                        Pages
                      </LinkButton>
                    </>
                  )}
                </div>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
