"use client";

import { useParams, useRouter } from "next/navigation";
import { WordPressContentEditor } from "@/components/cms/WordPressContentEditor";
import { PageLoader } from "@/components/ui";
import { useCreateWordPressPage } from "@/lib/api/hooks";
import { useAuth } from "@/lib/auth/auth-context";
import type { WordPressContentPayload } from "@/lib/api/types";

export default function NewWordPressPage() {
  const params = useParams<{ connectionId: string }>();
  const connectionId = params.connectionId;
  const router = useRouter();
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";

  const createMutation = useCreateWordPressPage(orgId, connectionId);

  if (!currentOrg) return <PageLoader label="Select a workspace…" />;

  const handleSave = async (payload: WordPressContentPayload) => {
    const created = await createMutation.mutateAsync(payload);
    router.push(`/workspace/cms/wordpress/${connectionId}/pages/${created.id}/edit`);
  };

  return (
    <WordPressContentEditor
      kind="page"
      mode="create"
      connectionId={connectionId}
      onSave={handleSave}
      isSaving={createMutation.isPending}
    />
  );
}
