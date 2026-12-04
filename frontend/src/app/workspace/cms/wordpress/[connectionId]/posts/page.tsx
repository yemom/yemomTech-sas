"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import { WordPressContentList } from "@/components/cms/WordPressContentList";
import { PageLoader } from "@/components/ui";
import { useDeleteWordPressPost, useWordPressPosts } from "@/lib/api/hooks";
import { useAuth } from "@/lib/auth/auth-context";

export default function WordPressPostsPage() {
  const params = useParams<{ connectionId: string }>();
  const connectionId = params.connectionId;
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";

  const [page, setPage] = useState(1);
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState("");
  const [orderby, setOrderby] = useState("modified");
  const [order, setOrder] = useState("desc");

  const posts = useWordPressPosts(orgId || null, connectionId, {
    page,
    perPage: 10,
    search: search || undefined,
    status: status || undefined,
    orderby,
    order,
  });

  const deleteMutation = useDeleteWordPressPost(orgId, connectionId);

  if (!currentOrg) return <PageLoader label="Select a workspace…" />;

  return (
    <WordPressContentList
      kind="post"
      connectionId={connectionId}
      data={posts.data}
      isLoading={posts.isPending}
      isFetching={posts.isFetching}
      error={posts.error}
      page={page}
      search={search}
      status={status}
      orderby={orderby}
      order={order}
      onPageChange={setPage}
      onSearchChange={setSearch}
      onStatusChange={setStatus}
      onSortChange={(nextOrderBy, nextOrder) => {
        setOrderby(nextOrderBy);
        setOrder(nextOrder);
      }}
      onRefresh={() => void posts.refetch()}
      onDelete={(id) => deleteMutation.mutateAsync(id)}
      isDeleting={deleteMutation.isPending}
    />
  );
}
