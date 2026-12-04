"use client";

export interface ApplicationHeaderProps {
  isMobile: boolean;
  sidebarCollapsed: boolean;
  onToggleSidebar: () => void;
  onToggleMobileDrawer: (open: boolean) => void;
  user: { firstName: string; lastName: string; email: string } | null;
  currentOrg: { name: string; role: string } | null;
  memberships: { organizationId: string; name: string; role: string }[];
  onSelectOrg: (organizationId: string) => void;
}

/** Compact top header. NOT a second global navbar. */
export function ApplicationHeader({
  isMobile,
  onToggleMobileDrawer,
  currentOrg,
}: ApplicationHeaderProps) {
  return (
    <header className="sticky top-0 z-30 flex h-14 items-center gap-3 border-b border-slate-200 bg-white/95 px-4 backdrop-blur sm:px-6">
      {isMobile && (
        <button
          type="button"
          onClick={() => onToggleMobileDrawer(true)}
          aria-label="Open navigation"
          className="rounded-lg p-1.5 text-slate-600 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-500"
        >
          <svg className="size-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16" /></svg>
        </button>
      )}
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium text-slate-700">{currentOrg?.name ?? "Workspace"}</p>
      </div>
    </header>
  );
}
