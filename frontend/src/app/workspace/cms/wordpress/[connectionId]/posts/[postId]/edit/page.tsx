"use client";

import { useParams, useRouter } from "next/navigation";
import { WordPressContentEditor } from "@/components/cms/WordPressContentEditor";
import { ErrorCallout, PageLoader } from "@/components/ui";
import { errorMessage } from "@/lib/api/client";
import {
  useDeleteWordPressPost,
  usePublishWordPressPost,
  useUpdateWordPressPost,
  useWordPressPost,
} from "@/lib/api/hooks";
import { useAuth } from "@/lib/auth/auth-context";
import type { WordPressContentPayload } from "@/lib/api/types";

export default function EditWordPressPostPage() {
  const params = useParams<{ connectionId: string; postId: string }>();
  const { connectionId, postId } = params;
  const router = useRouter();
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";

  const post = useWordPressPost(orgId || null, connectionId, postId);
  const updateMutation = useUpdateWordPressPost(orgId, connectionId, postId);
  const publishMutation = usePublishWordPressPost(orgId, connectionId, postId);
  const deleteMutation = useDeleteWordPressPost(orgId, connectionId);

  if (!currentOrg || post.isPending) {
    return <PageLoader label="Loading WordPress post…" />;
  }

  if (post.error) {
    return <ErrorCallout message={errorMessage(post.error)} />;
  }

  if (!post.data) return null;

  const handleSave = async (payload: WordPressContentPayload) => {
    await updateMutation.mutateAsync(payload);
    void post.refetch();
  };

  const handlePublish = async () => {
    await publishMutation.mutateAsync();
    void post.refetch();
  };

  const handleDelete = async () => {
    await deleteMutation.mutateAsync(Number(postId));
    router.push(`/workspace/cms/wordpress/${connectionId}/posts`);
  };

  return (
    <WordPressContentEditor
      kind="post"
      mode="edit"
      connectionId={connectionId}
      initialData={post.data}
      onSave={handleSave}
      onPublish={handlePublish}
      onDelete={handleDelete}
      isSaving={updateMutation.isPending}
      isPublishing={publishMutation.isPending}
      isDeleting={deleteMutation.isPending}
    />
  );
}
