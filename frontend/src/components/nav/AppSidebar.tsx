"use client";

import { useCallback } from "react";
import { SidebarFooter } from "./SidebarFooter";
import { SidebarHeader } from "./SidebarHeader";
import { SidebarNavigation } from "./SidebarNavigation";
import type { NavGroup } from "./nav-config";

export interface AppSidebarProps {
  collapsed: boolean;
  onToggle: () => void;
  sections: NavGroup[];
  user: { firstName: string; lastName: string; email: string } | null;
  currentOrg: { name: string; role: string } | null;
  memberships: { organizationId: string; name: string; role: string }[];
  onSelectOrg: (organizationId: string) => void;
  onLogout: () => void;
  pathname: string;
  /** Called when a nav link is selected (e.g. close mobile drawer). */
  onItemClick?: (href: string) => void;
}

/** Persistent desktop/tablet sidebar. Content margin adjusts on collapse. */
export function AppSidebar({
  collapsed,
  onToggle,
  sections,
  user,
  currentOrg,
  onLogout,
  onItemClick,
}: AppSidebarProps) {
  const handleItemClick = useCallback((href: string) => onItemClick?.(href), [onItemClick]);

  return (
    <aside
      className={`fixed left-0 top-0 bottom-0 z-40 flex flex-col border-r border-slate-200 bg-white transition-all duration-300 ease-out ${collapsed ? "w-16" : "w-64"}`}
      aria-label="Main navigation"
    >
      <SidebarHeader collapsed={collapsed} onToggle={onToggle} />
      <SidebarNavigation sections={sections} collapsed={collapsed} onItemClick={handleItemClick} />
      <SidebarFooter user={user} currentOrg={currentOrg} onLogout={onLogout} collapsed={collapsed} />
    </aside>
  );
}
