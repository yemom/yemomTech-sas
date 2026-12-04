"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import { WordPressContentList } from "@/components/cms/WordPressContentList";
import { PageLoader } from "@/components/ui";
import { useDeleteWordPressPage, useWordPressPages } from "@/lib/api/hooks";
import { useAuth } from "@/lib/auth/auth-context";

export default function WordPressPagesPage() {
  const params = useParams<{ connectionId: string }>();
  const connectionId = params.connectionId;
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";

  const [page, setPage] = useState(1);
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState("");
  const [orderby, setOrderby] = useState("modified");
  const [order, setOrder] = useState("desc");

  const pages = useWordPressPages(orgId || null, connectionId, {
    page,
    perPage: 10,
    search: search || undefined,
    status: status || undefined,
    orderby,
    order,
  });

  const deleteMutation = useDeleteWordPressPage(orgId, connectionId);

  if (!currentOrg) return <PageLoader label="Select a workspace…" />;

  return (
    <WordPressContentList
      kind="page"
      connectionId={connectionId}
      data={pages.data}
      isLoading={pages.isPending}
      isFetching={pages.isFetching}
      error={pages.error}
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
      onRefresh={() => void pages.refetch()}
      onDelete={(id) => deleteMutation.mutateAsync(id)}
      isDeleting={deleteMutation.isPending}
    />
  );
}
