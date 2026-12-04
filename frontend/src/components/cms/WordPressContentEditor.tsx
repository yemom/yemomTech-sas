"use client";

import Link from "next/link";
import { useState } from "react";
import {
  Badge,
  Button,
  Card,
  ErrorCallout,
  Field,
  Input,
} from "@/components/ui";
import { ApiError, errorMessage } from "@/lib/api/client";
import { can } from "@/lib/api/permissions";
import { useAuth } from "@/lib/auth/auth-context";
import type {
  WordPressContentPayload,
  WordPressContentStatus,
  WordPressPage,
  WordPressPost,
} from "@/lib/api/types";

interface WordPressContentEditorProps {
  kind: "post" | "page";
  mode: "create" | "edit";
  connectionId: string;
  initialData?: WordPressPost | WordPressPage;
  onSave: (payload: WordPressContentPayload) => Promise<void>;
  onPublish?: () => Promise<void>;
  onDelete?: () => Promise<void>;
  isSaving: boolean;
  isPublishing?: boolean;
  isDeleting?: boolean;
}

/**
 * Strips potentially executable HTML tags for a safe local preview without
 * injecting raw HTML via dangerouslySetInnerHTML.
 */
function buildSafeLocalBlocks(rawHtml: string): string[] {
  return rawHtml
    .replace(/<script[\s\S]*?>[\s\S]*?<\/script>/gi, "")
    .replace(/<style[\s\S]*?>[\s\S]*?<\/style>/gi, "")
    .replace(/<\/(p|h1|h2|h3|h4|h5|h6|li|div|blockquote)>/gi, "\n")
    .replace(/<br\s*\/?>/gi, "\n")
    .replace(/<[^>]+>/g, "")
    .split(/\n+/)
    .map((line) => line.trim())
    .filter(Boolean);
}

export function WordPressContentEditor({
  kind,
  mode,
  connectionId,
  initialData,
  onSave,
  onPublish,
  onDelete,
  isSaving,
  isPublishing = false,
  isDeleting = false,
}: WordPressContentEditorProps) {
  const { currentOrg } = useAuth();
  const mayManage = currentOrg ? can(currentOrg.role, "CMS_MANAGE") : false;
  const mayPublish = currentOrg ? can(currentOrg.role, "CMS_PUBLISH") : false;

  const isEdit = mode === "edit";
  const rawEditable = isEdit ? (initialData?.rawEditable ?? false) : true;
  const canSubmitForm = mayManage && rawEditable;

  const [title, setTitle] = useState(initialData?.titleRaw ?? "");
  const [slug, setSlug] = useState(initialData?.slug ?? "");
  const [content, setContent] = useState(initialData?.contentRaw ?? "");
  const [excerpt, setExcerpt] = useState(initialData?.excerptRaw ?? "");
  const [status, setStatus] = useState<WordPressContentStatus>(
    (initialData?.status as WordPressContentStatus) ?? "draft",
  );
  const [parentId, setParentId] = useState(
    kind === "page" && initialData && "parent" in initialData && initialData.parent
      ? String(initialData.parent)
      : "",
  );
  const [template, setTemplate] = useState(
    kind === "page" && initialData && "template" in initialData && initialData.template
      ? initialData.template
      : "",
  );

  const [activeTab, setActiveTab] = useState<"edit" | "preview">("edit");
  const [confirmPublish, setConfirmPublish] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [traceId, setTraceId] = useState<string | undefined>(undefined);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  const labelSingular = kind === "post" ? "Post" : "Page";
  const listPath = `/workspace/cms/wordpress/${connectionId}/${kind === "post" ? "posts" : "pages"}`;

  const buildPayload = (overrideStatus?: WordPressContentStatus): WordPressContentPayload => {
    const payload: WordPressContentPayload = {
      title: title.trim(),
      content,
      status: overrideStatus ?? status,
    };
    if (slug.trim()) payload.slug = slug.trim();
    if (excerpt.trim()) payload.excerpt = excerpt.trim();
    if (kind === "page") {
      const parsedParent = Number(parentId);
      if (parentId.trim() && !Number.isNaN(parsedParent)) {
        payload.parent = parsedParent;
      }
      if (template.trim()) {
        payload.template = template.trim();
      }
    }
    return payload;
  };

  const handleSave = async (overrideStatus?: WordPressContentStatus) => {
    setSubmitError(null);
    setTraceId(undefined);
    setSuccessMessage(null);

    if (!title.trim()) {
      setSubmitError("Title is required.");
      return;
    }

    try {
      await onSave(buildPayload(overrideStatus));
      if (overrideStatus) setStatus(overrideStatus);
      setSuccessMessage(
        overrideStatus === "draft"
          ? `${labelSingular} saved as draft on WordPress.`
          : `${labelSingular} saved on WordPress.`,
      );
    } catch (err) {
      setSubmitError(errorMessage(err));
      if (err instanceof ApiError) setTraceId(err.traceId);
    }
  };

  const handleConfirmPublish = async () => {
    setSubmitError(null);
    setTraceId(undefined);
    setSuccessMessage(null);
    try {
      if (isEdit && onPublish) {
        await onPublish();
      } else {
        await onSave(buildPayload("publish"));
      }
      setStatus("publish");
      setConfirmPublish(false);
      setSuccessMessage(`${labelSingular} published to WordPress.`);
    } catch (err) {
      setSubmitError(errorMessage(err));
      if (err instanceof ApiError) setTraceId(err.traceId);
    }
  };

  const handleConfirmDelete = async () => {
    if (!onDelete) return;
    setSubmitError(null);
    setTraceId(undefined);
    try {
      await onDelete();
    } catch (err) {
      setSubmitError(errorMessage(err));
      if (err instanceof ApiError) setTraceId(err.traceId);
    }
  };

  const previewBlocks = buildSafeLocalBlocks(content);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-sm text-slate-500">
            <Link href="/workspace/cms" className="hover:text-teal-700 hover:underline">
              CMS
            </Link>
            <span>/</span>
            <Link href={listPath} className="hover:text-teal-700 hover:underline">
              {kind === "post" ? "Posts" : "Pages"}
            </Link>
            <span>/</span>
            <span className="text-slate-700">{isEdit ? "Edit" : "New"}</span>
          </div>
          <div className="mt-1 flex items-center gap-3">
            <h1 className="text-2xl font-bold text-slate-900">
              {isEdit ? `Edit ${labelSingular}` : `New WordPress ${labelSingular}`}
            </h1>
            {isEdit && initialData && <Badge status={status} />}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {isEdit && initialData?.previewUrl && (
            <a
              href={initialData.previewUrl}
              target="_blank"
              rel="noreferrer noopener"
              className="inline-flex items-center rounded-lg bg-white px-3 py-2 text-sm font-medium text-slate-700 ring-1 ring-slate-300 hover:bg-slate-50"
            >
              WordPress Preview ↗
            </a>
          )}
          {isEdit && status === "publish" && initialData?.link && (
            <a
              href={initialData.link}
              target="_blank"
              rel="noreferrer noopener"
              className="inline-flex items-center rounded-lg bg-emerald-50 px-3 py-2 text-sm font-medium text-emerald-700 ring-1 ring-emerald-200 hover:bg-emerald-100"
            >
              View Live Page ↗
            </a>
          )}
        </div>
      </div>

      {isEdit && !rawEditable && (
        <ErrorCallout message="Raw editable content is unavailable because the connected WordPress user lacks edit permissions for this item. Editing is disabled to prevent corrupting rendered HTML." />
      )}

      {submitError ? <ErrorCallout message={submitError} traceId={traceId} /> : null}

      {successMessage && (
        <div
          className="rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-800 ring-1 ring-inset ring-emerald-200"
          role="status"
        >
          {successMessage}
        </div>
      )}

      {/* Mode tabs */}
      <div className="flex gap-2 border-b border-slate-200">
        <button
          type="button"
          onClick={() => setActiveTab("edit")}
          className={`border-b-2 px-4 py-2 text-sm font-medium ${
            activeTab === "edit"
              ? "border-teal-700 text-teal-800"
              : "border-transparent text-slate-500 hover:text-slate-700"
          }`}
        >
          Editor
        </button>
        <button
          type="button"
          onClick={() => setActiveTab("preview")}
          className={`border-b-2 px-4 py-2 text-sm font-medium ${
            activeTab === "preview"
              ? "border-teal-700 text-teal-800"
              : "border-transparent text-slate-500 hover:text-slate-700"
          }`}
        >
          Local Editor Preview
        </button>
      </div>

      {activeTab === "edit" ? (
        <Card>
          <div className="space-y-4">
            <Field label="Title" htmlFor="wp-title" required>
              <Input
                id="wp-title"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                disabled={!canSubmitForm}
                placeholder={`Enter ${labelSingular.toLowerCase()} title`}
              />
            </Field>

            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Slug" htmlFor="wp-slug" hint="Optional URL slug">
                <Input
                  id="wp-slug"
                  value={slug}
                  onChange={(e) => setSlug(e.target.value)}
                  disabled={!canSubmitForm}
                  placeholder="auto-generated-from-title"
                />
              </Field>

              <Field
                label="Status"
                htmlFor="wp-status"
                hint={
                  mayPublish
                    ? "Use the Publish button below for explicit live publishing."
                    : "Your role can prepare drafts; an Owner or Admin must publish."
                }
              >
                <select
                  id="wp-status"
                  value={status}
                  disabled={!canSubmitForm}
                  onChange={(e) => setStatus(e.target.value as WordPressContentStatus)}
                  className="block w-full rounded-lg border-0 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm ring-1 ring-inset ring-slate-300 focus:ring-2 focus:ring-teal-600 disabled:bg-slate-100"
                >
                  <option value="draft">Draft</option>
                  <option value="pending">Pending review</option>
                  <option value="private">Private</option>
                  {(mayPublish || status === "publish") && (
                    <option value="publish" disabled={!mayPublish}>
                      Published
                    </option>
                  )}
                </select>
              </Field>
            </div>

            {kind === "page" && (
              <div className="grid gap-4 sm:grid-cols-2">
                <Field label="Parent Page ID" htmlFor="wp-parent" hint="Optional numeric WordPress parent ID">
                  <Input
                    id="wp-parent"
                    value={parentId}
                    onChange={(e) => setParentId(e.target.value)}
                    disabled={!canSubmitForm}
                    placeholder="0"
                  />
                </Field>
                <Field label="Template" htmlFor="wp-template" hint="Optional WordPress page template">
                  <Input
                    id="wp-template"
                    value={template}
                    onChange={(e) => setTemplate(e.target.value)}
                    disabled={!canSubmitForm}
                    placeholder="Default template"
                  />
                </Field>
              </div>
            )}

            <Field label="Content (HTML / Gutenberg blocks)" htmlFor="wp-content" required>
              <textarea
                id="wp-content"
                rows={12}
                value={content}
                onChange={(e) => setContent(e.target.value)}
                disabled={!canSubmitForm}
                placeholder="<p>Write your WordPress content here...</p>"
                className="block w-full rounded-lg border-0 bg-white px-3 py-2 font-mono text-sm text-slate-900 shadow-sm ring-1 ring-inset ring-slate-300 placeholder:text-slate-400 focus:ring-2 focus:ring-teal-600 disabled:bg-slate-100"
              />
            </Field>

            <Field label="Excerpt" htmlFor="wp-excerpt" hint="Optional short summary">
              <textarea
                id="wp-excerpt"
                rows={3}
                value={excerpt}
                onChange={(e) => setExcerpt(e.target.value)}
                disabled={!canSubmitForm}
                placeholder="Brief summary for search and archive pages..."
                className="block w-full rounded-lg border-0 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm ring-1 ring-inset ring-slate-300 placeholder:text-slate-400 focus:ring-2 focus:ring-teal-600 disabled:bg-slate-100"
              />
            </Field>
          </div>
        </Card>
      ) : (
        <Card>
          <div className="space-y-4">
            <div className="rounded-lg bg-amber-50 px-4 py-3 text-xs text-amber-800 ring-1 ring-inset ring-amber-200">
              <strong>Local Editor Preview:</strong> This is a sanitized text preview of your draft
              content. It does not load your live WordPress theme CSS/scripts. Use{" "}
              <em>WordPress Preview</em> after saving a draft to inspect the live theme rendering.
            </div>
            <h2 className="text-xl font-bold text-slate-900">{title || "(Untitled)"}</h2>
            {excerpt && <p className="text-sm italic text-slate-600">{excerpt}</p>}
            <div className="space-y-3 border-t border-slate-100 pt-4 text-sm text-slate-800">
              {previewBlocks.length === 0 ? (
                <p className="text-slate-400">No content entered yet.</p>
              ) : (
                previewBlocks.map((block, idx) => <p key={idx}>{block}</p>)
              )}
            </div>
          </div>
        </Card>
      )}

      {/* Action bar */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex flex-wrap items-center gap-2">
          {canSubmitForm && (
            <>
              <Button
                variant="secondary"
                loading={isSaving}
                onClick={() => handleSave("draft")}
              >
                Save Draft
              </Button>
              <Button
                loading={isSaving}
                onClick={() => handleSave()}
              >
                {isEdit ? "Save Changes" : "Create"}
              </Button>
            </>
          )}

          {mayPublish && rawEditable && status !== "publish" && (
            confirmPublish ? (
              <div className="flex items-center gap-2 rounded-lg bg-amber-50 px-3 py-1.5 ring-1 ring-amber-200">
                <span className="text-xs font-medium text-amber-900">
                  Publish live to WordPress?
                </span>
                <Button
                  loading={isPublishing || isSaving}
                  onClick={handleConfirmPublish}
                >
                  Confirm Publish
                </Button>
                <Button variant="ghost" onClick={() => setConfirmPublish(false)}>
                  Cancel
                </Button>
              </div>
            ) : (
              <Button variant="primary" onClick={() => setConfirmPublish(true)}>
                Publish
              </Button>
            )
          )}
        </div>

        {isEdit && mayManage && onDelete && (
          <div>
            {confirmDelete ? (
              <div className="flex items-center gap-2">
                <Button variant="danger" loading={isDeleting} onClick={handleConfirmDelete}>
                  Confirm Move to Trash
                </Button>
                <Button variant="ghost" onClick={() => setConfirmDelete(false)}>
                  Cancel
                </Button>
              </div>
            ) : (
              <Button variant="danger" onClick={() => setConfirmDelete(true)}>
                Move to Trash
              </Button>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
