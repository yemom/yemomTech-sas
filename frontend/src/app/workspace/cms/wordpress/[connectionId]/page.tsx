"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useState } from "react";
import {
  Badge,
  Button,
  Card,
  ErrorCallout,
  LinkButton,
  PageLoader,
} from "@/components/ui";
import { errorMessage } from "@/lib/api/client";
import {
  useCmsSyncLogs,
  useDeleteWordPressConnection,
  useDisconnectWordPressConnection,
  useSyncWordPress,
  useValidateWordPressConnection,
  useWordPressConnection,
} from "@/lib/api/hooks";
import { can } from "@/lib/api/permissions";
import { useAuth } from "@/lib/auth/auth-context";
import type { WordPressSyncSummary } from "@/lib/api/types";

export default function WordPressConnectionDetailPage() {
  const params = useParams<{ connectionId: string }>();
  const connectionId = params.connectionId;
  const router = useRouter();
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";

  const connection = useWordPressConnection(orgId || null, connectionId);
  const syncLogs = useCmsSyncLogs(orgId || null, connectionId, 0);
  const validateMutation = useValidateWordPressConnection(orgId, connectionId);
  const syncMutation = useSyncWordPress(orgId, connectionId);
  const disconnectMutation = useDisconnectWordPressConnection(orgId, connectionId);
  const deleteMutation = useDeleteWordPressConnection(orgId);

  const [actionError, setActionError] = useState<string | null>(null);
  const [syncSummary, setSyncSummary] = useState<WordPressSyncSummary | null>(null);
  const [confirmDisconnect, setConfirmDisconnect] = useState(false);

  const mayManage = currentOrg ? can(currentOrg.role, "CMS_MANAGE") : false;

  if (!currentOrg || connection.isPending) {
    return <PageLoader label="Loading WordPress connection…" />;
  }

  if (connection.error) {
    return <ErrorCallout message={errorMessage(connection.error)} />;
  }

  const conn = connection.data;
  if (!conn) return null;

  const isDisconnected = conn.connectionStatus === "DISCONNECTED";

  const handleValidate = async () => {
    setActionError(null);
    try {
      await validateMutation.mutateAsync();
      void syncLogs.refetch();
    } catch (err) {
      setActionError(errorMessage(err));
    }
  };

  const handleSync = async () => {
    setActionError(null);
    try {
      const summary = await syncMutation.mutateAsync();
      setSyncSummary(summary);
      void syncLogs.refetch();
    } catch (err) {
      setActionError(errorMessage(err));
    }
  };

  const handleDisconnect = async () => {
    setActionError(null);
    try {
      await disconnectMutation.mutateAsync();
      setConfirmDisconnect(false);
      void syncLogs.refetch();
    } catch (err) {
      setActionError(errorMessage(err));
    }
  };

  const handleDelete = async () => {
    setActionError(null);
    try {
      await deleteMutation.mutateAsync(conn.id);
      router.push("/workspace/cms");
    } catch (err) {
      setActionError(errorMessage(err));
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-sm text-slate-500">
            <Link href="/workspace/cms" className="hover:text-teal-700 hover:underline">
              CMS
            </Link>
            <span>/</span>
            <span className="text-slate-700">{conn.siteName}</span>
          </div>
          <div className="mt-1 flex items-center gap-3">
            <h1 className="text-2xl font-bold text-slate-900">{conn.siteName}</h1>
            <Badge status={conn.connectionStatus} />
          </div>
          <a
            href={conn.siteUrl}
            target="_blank"
            rel="noreferrer noopener"
            className="mt-1 inline-block text-sm text-teal-700 hover:underline"
          >
            {conn.siteUrl} ↗
          </a>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {!isDisconnected && (
            <>
              <LinkButton href={`/workspace/cms/wordpress/${conn.id}/posts`}>
                Manage Posts
              </LinkButton>
              <LinkButton href={`/workspace/cms/wordpress/${conn.id}/pages`} variant="secondary">
                Manage Pages
              </LinkButton>
            </>
          )}
          {mayManage && !isDisconnected && (
            <>
              <Button
                variant="secondary"
                loading={validateMutation.isPending}
                onClick={handleValidate}
              >
                Validate
              </Button>
              <Button
                variant="secondary"
                loading={syncMutation.isPending}
                onClick={handleSync}
              >
                Sync Now
              </Button>
            </>
          )}
        </div>
      </div>

      {actionError ? <ErrorCallout message={actionError} /> : null}

      {syncSummary && (
        <div className="rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-800 ring-1 ring-inset ring-emerald-200">
          Synchronized with WordPress: <strong>{syncSummary.totalPosts}</strong> posts and{" "}
          <strong>{syncSummary.totalPages}</strong> pages available.
        </div>
      )}

      <div className="grid gap-4 md:grid-cols-2">
        <Card>
          <h2 className="text-sm font-semibold text-slate-900">Connection Details</h2>
          <dl className="mt-3 grid grid-cols-2 gap-3 text-sm">
            <div>
              <dt className="text-xs text-slate-500">Username</dt>
              <dd className="font-medium text-slate-900">{conn.username}</dd>
            </div>
            <div>
              <dt className="text-xs text-slate-500">Remote User</dt>
              <dd className="font-medium text-slate-900">
                {conn.remoteUserName ?? "—"}
                {conn.remoteUserId ? ` (#${conn.remoteUserId})` : ""}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-slate-500">Last Validated</dt>
              <dd className="font-medium text-slate-900">
                {conn.lastValidatedAt
                  ? new Intl.DateTimeFormat("en-GB", {
                      dateStyle: "medium",
                      timeStyle: "short",
                    }).format(new Date(conn.lastValidatedAt))
                  : "—"}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-slate-500">Last Synced</dt>
              <dd className="font-medium text-slate-900">
                {conn.lastSyncedAt
                  ? new Intl.DateTimeFormat("en-GB", {
                      dateStyle: "medium",
                      timeStyle: "short",
                    }).format(new Date(conn.lastSyncedAt))
                  : "Not synced yet"}
              </dd>
            </div>
          </dl>
        </Card>

        <Card className="flex flex-col justify-between gap-4">
          <div>
            <h2 className="text-sm font-semibold text-slate-900">Connection Lifecycle</h2>
            <p className="mt-1 text-xs text-slate-500">
              Disconnecting purges the encrypted Application Password immediately.
            </p>
          </div>
          {mayManage && (
            <div className="flex flex-wrap items-center gap-2">
              {!isDisconnected ? (
                confirmDisconnect ? (
                  <>
                    <Button
                      variant="danger"
                      loading={disconnectMutation.isPending}
                      onClick={handleDisconnect}
                    >
                      Confirm Disconnect
                    </Button>
                    <Button variant="ghost" onClick={() => setConfirmDisconnect(false)}>
                      Cancel
                    </Button>
                  </>
                ) : (
                  <Button variant="danger" onClick={() => setConfirmDisconnect(true)}>
                    Disconnect
                  </Button>
                )
              ) : (
                <>
                  <LinkButton href="/workspace/cms/wordpress/connect">Reconnect</LinkButton>
                  <Button
                    variant="danger"
                    loading={deleteMutation.isPending}
                    onClick={handleDelete}
                  >
                    Delete Record
                  </Button>
                </>
              )}
            </div>
          )}
        </Card>
      </div>

      {/* Recent Sync Logs */}
      <Card className="overflow-x-auto p-0">
        <div className="border-b border-slate-200 px-4 py-3">
          <h2 className="text-sm font-semibold text-slate-900">Recent Synchronization Activity</h2>
        </div>
        {syncLogs.isPending ? (
          <PageLoader label="Loading sync logs…" />
        ) : (syncLogs.data?.content ?? []).length === 0 ? (
          <p className="px-4 py-6 text-sm text-slate-500">No synchronization events recorded yet.</p>
        ) : (
          <table className="min-w-full divide-y divide-slate-200 text-sm">
            <thead className="bg-slate-50">
              <tr>
                <th className="px-4 py-2.5 text-left font-medium text-slate-600">Operation</th>
                <th className="px-4 py-2.5 text-left font-medium text-slate-600">Resource</th>
                <th className="px-4 py-2.5 text-left font-medium text-slate-600">Status</th>
                <th className="px-4 py-2.5 text-left font-medium text-slate-600">Details</th>
                <th className="px-4 py-2.5 text-left font-medium text-slate-600">Time</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {(syncLogs.data?.content ?? []).map((entry) => (
                <tr key={entry.id}>
                  <td className="px-4 py-2.5 font-medium text-slate-900">{entry.operation}</td>
                  <td className="px-4 py-2.5 text-slate-600">
                    {entry.resourceType}
                    {entry.remoteResourceId ? ` #${entry.remoteResourceId}` : ""}
                  </td>
                  <td className="px-4 py-2.5">
                    <Badge status={entry.status} />
                  </td>
                  <td className="px-4 py-2.5 text-xs text-slate-500">
                    {entry.sanitizedErrorMessage || "OK"}
                  </td>
                  <td className="px-4 py-2.5 text-xs text-slate-500">
                    {new Intl.DateTimeFormat("en-GB", {
                      dateStyle: "short",
                      timeStyle: "medium",
                    }).format(new Date(entry.executedAt))}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
    </div>
  );
}
