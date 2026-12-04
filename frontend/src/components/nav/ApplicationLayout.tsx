"use client";

import { usePathname } from "next/navigation";
import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from "react";
import { Badge } from "@/components/ui";
import { useAuth } from "@/lib/auth/auth-context";
import { filterNavigationForRole, NAVIGATION_SECTIONS } from "@/components/nav/nav-config";
import { AppSidebar } from "@/components/nav/AppSidebar";
import { MobileSidebarDrawer } from "@/components/nav/MobileSidebarDrawer";
import { ApplicationHeader } from "@/components/nav/ApplicationHeader";
import { BreadcrumbNavigation } from "@/components/nav/BreadcrumbNavigation";

const SIDEBAR_STORAGE_KEY = "YemomBizGrow.sidebar_collapsed";
const MOBILE_QUERY = "(max-width: 767px)";

function subscribeMatchMedia(onChange: () => void): () => void {
  if (typeof window === "undefined") return () => {};
  const media = window.matchMedia(MOBILE_QUERY);
  media.addEventListener("change", onChange);
  return () => media.removeEventListener("change", onChange);
}
function getIsMobileSnapshot(): boolean {
  return typeof window !== "undefined" && window.matchMedia(MOBILE_QUERY).matches;
}
function getServerMobileSnapshot(): boolean {
  return false;
}

function readStoredCollapsed(): boolean {
  if (typeof window === "undefined") return false;
  try {
    return window.localStorage.getItem(SIDEBAR_STORAGE_KEY) === "true";
  } catch {
    return false;
  }
}

export interface ApplicationLayoutProps {
  children: ReactNode;
}

/**
 * Single authenticated application shell used by every workspace module.
 * Persistent collapsible sidebar (desktop/tablet) + slide-in drawer (mobile),
 * compact top header, breadcrumbs, consistent padding. No second global navbar.
 * Collapsed preference persisted in localStorage. Hydration-safe.
 */
export function ApplicationLayout({ children }: ApplicationLayoutProps) {
  const { user, memberships, currentOrg, selectOrg, logout, reloadMe } = useAuth();
  const pathname = usePathname();

  const [sidebarCollapsed, setSidebarCollapsed] = useState<boolean>(readStoredCollapsed);
  const [mobileDrawerOpen, setMobileDrawerOpen] = useState<boolean>(false);
  const isMobile = useSyncExternalStore(subscribeMatchMedia, getIsMobileSnapshot, getServerMobileSnapshot);

  // Close drawer when crossing to desktop.
  useEffect(() => {
    const media = typeof window !== "undefined" ? window.matchMedia(MOBILE_QUERY) : null;
    if (!media) return;
    const handler = () => {
      if (!media.matches) setMobileDrawerOpen(false);
    };
    media.addEventListener("change", handler);
    return () => media.removeEventListener("change", handler);
  }, []);

  const toggleSidebar = useCallback(() => {
    setSidebarCollapsed((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(SIDEBAR_STORAGE_KEY, String(next));
      } catch {
        /* ignore */
      }
      return next;
    });
  }, []);

  const sections = useMemo(
    () => filterNavigationForRole(NAVIGATION_SECTIONS, user ? currentOrg?.role ?? null : null),
    [user, currentOrg?.role],
  );

  const marginClass = isMobile ? "" : sidebarCollapsed ? "ml-16" : "ml-64";

  return (
    <div className="min-h-screen bg-slate-50">
      {!isMobile && (
        <AppSidebar
          collapsed={sidebarCollapsed}
          onToggle={toggleSidebar}
          sections={sections}
          user={user}
          currentOrg={currentOrg}
          memberships={memberships}
          onSelectOrg={selectOrg}
          onLogout={logout}
          pathname={pathname}
        />
      )}

      {isMobile && (
        <MobileSidebarDrawer
          open={mobileDrawerOpen}
          onClose={setMobileDrawerOpen}
          sections={sections}
          user={user}
          currentOrg={currentOrg}
          memberships={memberships}
          onSelectOrg={selectOrg}
          onLogout={logout}
          pathname={pathname}
          onToggleSidebar={toggleSidebar}
        />
      )}

      <div className={`${marginClass} transition-[margin] duration-200 ease-out`}>
        <ApplicationHeader
          isMobile={isMobile}
          sidebarCollapsed={sidebarCollapsed}
          onToggleSidebar={toggleSidebar}
          onToggleMobileDrawer={setMobileDrawerOpen}
          user={user}
          currentOrg={currentOrg}
          memberships={memberships}
          onSelectOrg={selectOrg}
        />

        {user && !user.emailVerified && (
          <div className="border-b border-blue-200 bg-blue-50 px-4 py-2.5 text-center text-sm text-blue-900">
            <span>Please verify your email address (<strong>{user.email}</strong>) to secure your account.</span>
            <button type="button" onClick={() => void reloadMe()} className="ml-1 font-semibold underline hover:text-blue-700">
              Refresh session
            </button>
          </div>
        )}

        {currentOrg?.status === "SUSPENDED" && (
          <div className="border-b border-amber-200 bg-amber-50 px-4 py-2.5 text-center text-sm text-amber-800">
            <Badge status="SUSPENDED">Suspended</Badge> this workspace is read-only until it is reactivated.
          </div>
        )}

        <main className="min-h-[calc(100vh-4rem)] px-4 py-8 sm:px-6">
          <BreadcrumbNavigation pathname={pathname} sections={sections} />
          {children}
        </main>
      </div>
    </div>
  );
}
