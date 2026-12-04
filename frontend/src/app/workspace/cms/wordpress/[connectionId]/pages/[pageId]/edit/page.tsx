"use client";

import { useParams, useRouter } from "next/navigation";
import { WordPressContentEditor } from "@/components/cms/WordPressContentEditor";
import { ErrorCallout, PageLoader } from "@/components/ui";
import { errorMessage } from "@/lib/api/client";
import {
  useDeleteWordPressPage,
  usePublishWordPressPage,
  useUpdateWordPressPage,
  useWordPressPage,
} from "@/lib/api/hooks";
import { useAuth } from "@/lib/auth/auth-context";
import type { WordPressContentPayload } from "@/lib/api/types";

export default function EditWordPressPage() {
  const params = useParams<{ connectionId: string; pageId: string }>();
  const { connectionId, pageId } = params;
  const router = useRouter();
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";

  const pageData = useWordPressPage(orgId || null, connectionId, pageId);
  const updateMutation = useUpdateWordPressPage(orgId, connectionId, pageId);
  const publishMutation = usePublishWordPressPage(orgId, connectionId, pageId);
  const deleteMutation = useDeleteWordPressPage(orgId, connectionId);

  if (!currentOrg || pageData.isPending) {
    return <PageLoader label="Loading WordPress page…" />;
  }

  if (pageData.error) {
    return <ErrorCallout message={errorMessage(pageData.error)} />;
  }

  if (!pageData.data) return null;

  const handleSave = async (payload: WordPressContentPayload) => {
    await updateMutation.mutateAsync(payload);
    void pageData.refetch();
  };

  const handlePublish = async () => {
    await publishMutation.mutateAsync();
    void pageData.refetch();
  };

  const handleDelete = async () => {
    await deleteMutation.mutateAsync(Number(pageId));
    router.push(`/workspace/cms/wordpress/${connectionId}/pages`);
  };

  return (
    <WordPressContentEditor
      kind="page"
      mode="edit"
      connectionId={connectionId}
      initialData={pageData.data}
      onSave={handleSave}
      onPublish={handlePublish}
      onDelete={handleDelete}
      isSaving={updateMutation.isPending}
      isPublishing={publishMutation.isPending}
      isDeleting={deleteMutation.isPending}
    />
  );
}
