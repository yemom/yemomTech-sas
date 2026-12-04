"use client";

import Link from "next/link";
import { useState } from "react";
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorCallout,
  Input,
  LinkButton,
  PageLoader,
} from "@/components/ui";
import { errorMessage } from "@/lib/api/client";
import { can } from "@/lib/api/permissions";
import { useAuth } from "@/lib/auth/auth-context";
import type { WordPressContentPage, WordPressPage, WordPressPost } from "@/lib/api/types";

type ContentKind = "post" | "page";

interface WordPressContentListProps {
  kind: ContentKind;
  connectionId: string;
  data: WordPressContentPage<WordPressPost | WordPressPage> | undefined;
  isLoading: boolean;
  isFetching: boolean;
  error: unknown;
  page: number;
  search: string;
  status: string;
  orderby: string;
  order: string;
  onPageChange: (nextPage: number) => void;
  onSearchChange: (nextSearch: string) => void;
  onStatusChange: (nextStatus: string) => void;
  onSortChange: (orderby: string, order: string) => void;
  onRefresh: () => void;
  onDelete: (id: number) => Promise<void>;
  isDeleting: boolean;
}

function stripHtml(html: string | null | undefined): string {
  if (!html) return "";
  return html.replace(/<[^>]*>/g, "").trim();
}

export function WordPressContentList({
  kind,
  connectionId,
  data,
  isLoading,
  isFetching,
  error,
  page,
  search,
  status,
  orderby,
  order,
  onPageChange,
  onSearchChange,
  onStatusChange,
  onSortChange,
  onRefresh,
  onDelete,
  isDeleting,
}: WordPressContentListProps) {
  const { currentOrg } = useAuth();
  const mayManage = currentOrg ? can(currentOrg.role, "CMS_MANAGE") : false;
  const [searchDraft, setSearchDraft] = useState(search);
  const [confirmDeleteId, setConfirmDeleteId] = useState<number | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const labelPlural = kind === "post" ? "Posts" : "Pages";
  const labelSingular = kind === "post" ? "Post" : "Page";
  const basePath = `/workspace/cms/wordpress/${connectionId}/${kind === "post" ? "posts" : "pages"}`;

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onPageChange(1);
    onSearchChange(searchDraft.trim());
  };

  const handleConfirmDelete = async (id: number) => {
    setDeleteError(null);
    try {
      await onDelete(id);
      setConfirmDeleteId(null);
    } catch (err) {
      setDeleteError(errorMessage(err));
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
            <Link
              href={`/workspace/cms/wordpress/${connectionId}`}
              className="hover:text-teal-700 hover:underline"
            >
              Connection
            </Link>
            <span>/</span>
            <span className="text-slate-700">{labelPlural}</span>
          </div>
          <h1 className="mt-1 text-2xl font-bold text-slate-900">WordPress {labelPlural}</h1>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="secondary" onClick={onRefresh} loading={isFetching && !isLoading}>
            Refresh
          </Button>
          {mayManage && <LinkButton href={`${basePath}/new`}>New {labelSingular}</LinkButton>}
        </div>
      </div>

      {/* Filters */}
      <Card>
        <form onSubmit={handleSearchSubmit} className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="sm:col-span-2">
            <label htmlFor="cms-search" className="sr-only">
              Search {labelPlural}
            </label>
            <div className="flex gap-2">
              <Input
                id="cms-search"
                placeholder={`Search ${labelPlural.toLowerCase()}…`}
                value={searchDraft}
                onChange={(e) => setSearchDraft(e.target.value)}
              />
              <Button type="submit" variant="secondary">
                Search
              </Button>
            </div>
          </div>

          <div>
            <label htmlFor="cms-status" className="sr-only">
              Filter by status
            </label>
            <select
              id="cms-status"
              value={status}
              onChange={(e) => {
                onPageChange(1);
                onStatusChange(e.target.value);
              }}
              className="block w-full rounded-lg border-0 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm ring-1 ring-inset ring-slate-300 focus:ring-2 focus:ring-teal-600"
            >
              <option value="">All statuses</option>
              <option value="publish">Published</option>
              <option value="draft">Draft</option>
              <option value="pending">Pending review</option>
              <option value="private">Private</option>
            </select>
          </div>

          <div>
            <label htmlFor="cms-sort" className="sr-only">
              Sort order
            </label>
            <select
              id="cms-sort"
              value={`${orderby}:${order}`}
              onChange={(e) => {
                const [nextOrderBy = "modified", nextOrder = "desc"] = e.target.value.split(":");
                onPageChange(1);
                onSortChange(nextOrderBy, nextOrder);
              }}
              className="block w-full rounded-lg border-0 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm ring-1 ring-inset ring-slate-300 focus:ring-2 focus:ring-teal-600"
            >
              <option value="modified:desc">Recently modified</option>
              <option value="date:desc">Newest created</option>
              <option value="date:asc">Oldest created</option>
              <option value="title:asc">Title (A–Z)</option>
            </select>
          </div>
        </form>
      </Card>

      {error ? <ErrorCallout message={errorMessage(error)} /> : null}
      {deleteError ? <ErrorCallout message={deleteError} /> : null}

      {isLoading ? (
        <PageLoader label={`Loading WordPress ${labelPlural.toLowerCase()}…`} />
      ) : !data || data.items.length === 0 ? (
        <EmptyState
          title={`No ${labelPlural.toLowerCase()} found`}
          description={
            search || status
              ? "Try clearing your search or status filter."
              : `Create your first WordPress ${labelSingular.toLowerCase()} directly from YemomBizGrow.`
          }
          action={
            mayManage ? (
              <LinkButton href={`${basePath}/new`}>Create {labelSingular}</LinkButton>
            ) : undefined
          }
        />
      ) : (
        <Card className="overflow-x-auto p-0">
          <table className="min-w-full divide-y divide-slate-200 text-sm">
            <thead className="bg-slate-50">
              <tr>
                <th className="px-4 py-3 text-left font-medium text-slate-600">Title</th>
                <th className="px-4 py-3 text-left font-medium text-slate-600">Status</th>
                <th className="px-4 py-3 text-left font-medium text-slate-600">Modified</th>
                <th className="px-4 py-3 text-right font-medium text-slate-600">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {data.items.map((item) => {
                const title = item.titleRaw || stripHtml(item.titleRendered) || "(Untitled)";
                return (
                  <tr key={item.id}>
                    <td className="px-4 py-3">
                      <Link
                        href={`${basePath}/${item.id}/edit`}
                        className="font-medium text-slate-900 hover:text-teal-700 hover:underline"
                      >
                        {title}
                      </Link>
                      {item.slug && (
                        <p className="mt-0.5 text-xs text-slate-500">/{item.slug}</p>
                      )}
                    </td>
                    <td className="px-4 py-3">
                      <Badge status={item.status} />
                    </td>
                    <td className="px-4 py-3 text-slate-500">
                      {item.modified
                        ? new Intl.DateTimeFormat("en-GB", {
                            dateStyle: "medium",
                            timeStyle: "short",
                          }).format(new Date(item.modified))
                        : "—"}
                    </td>
                    <td className="px-4 py-3 text-right">
                      <div className="flex flex-wrap items-center justify-end gap-2">
                        {item.status === "publish" && item.link && (
                          <a
                            href={item.link}
                            target="_blank"
                            rel="noreferrer noopener"
                            className="text-xs font-medium text-teal-700 hover:underline"
                          >
                            View live
                          </a>
                        )}
                        <LinkButton href={`${basePath}/${item.id}/edit`} variant="secondary">
                          Edit
                        </LinkButton>
                        {mayManage &&
                          (confirmDeleteId === item.id ? (
                            <div className="flex items-center gap-1">
                              <Button
                                variant="danger"
                                loading={isDeleting}
                                onClick={() => handleConfirmDelete(item.id)}
                              >
                                Confirm trash
                              </Button>
                              <Button
                                variant="ghost"
                                onClick={() => setConfirmDeleteId(null)}
                              >
                                Cancel
                              </Button>
                            </div>
                          ) : (
                            <Button
                              variant="danger"
                              onClick={() => setConfirmDeleteId(item.id)}
                            >
                              Trash
                            </Button>
                          ))}
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>

          {data.totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-slate-200 bg-slate-50 px-4 py-3 text-sm">
              <span className="text-slate-600">
                Page {data.page} of {data.totalPages} ({data.totalItems} total)
              </span>
              <div className="flex gap-2">
                <Button
                  variant="secondary"
                  disabled={page <= 1}
                  onClick={() => onPageChange(page - 1)}
                >
                  Previous
                </Button>
                <Button
                  variant="secondary"
                  disabled={page >= data.totalPages}
                  onClick={() => onPageChange(page + 1)}
                >
                  Next
                </Button>
              </div>
            </div>
          )}
        </Card>
      )}
    </div>
  );
}
