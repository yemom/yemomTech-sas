"use client";

import { useEffect, useRef } from "react";
import { AppSidebar } from "./AppSidebar";
import type { NavGroup } from "./nav-config";

export interface MobileSidebarDrawerProps {
  open: boolean;
  onClose: (open: boolean) => void;
  sections: NavGroup[];
  user: { firstName: string; lastName: string; email: string } | null;
  currentOrg: { name: string; role: string } | null;
  memberships: { organizationId: string; name: string; role: string }[];
  onSelectOrg: (organizationId: string) => void;
  onLogout: () => void;
  pathname: string;
  onToggleSidebar: () => void;
}

/** Mobile slide-in navigation drawer with backdrop, Escape-to-close, focus trap. */
export function MobileSidebarDrawer({
  open,
  onClose,
  sections,
  user,
  currentOrg,
  memberships,
  onSelectOrg,
  onLogout,
  pathname,
  onToggleSidebar,
}: MobileSidebarDrawerProps) {
  const drawerRef = useRef<HTMLDivElement>(null);
  const closeBtnRef = useRef<HTMLButtonElement>(null);
  const lastFocused = useRef<HTMLElement | null>(null);

  // Close on Escape; trap focus; restore focus on close. Close after navigation.
  useEffect(() => {
    if (!open) return;
    lastFocused.current = document.activeElement as HTMLElement | null;
    const t = window.setTimeout(() => closeBtnRef.current?.focus(), 0);

    function onKeyDown(e: KeyboardEvent) {
      if (e.key === "Escape") {
        e.preventDefault();
        onClose(false);
        return;
      }
      if (e.key !== "Tab") return;
      const focusables = drawerRef.current?.querySelectorAll<HTMLElement>(
        'a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])',
      );
      if (!focusables || focusables.length === 0) return;
      const list = Array.from(focusables);
      const first = list[0]!;
      const last = list[list.length - 1]!;
      if (e.shiftKey && document.activeElement === first) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault();
        first.focus();
      }
    }
    document.addEventListener("keydown", onKeyDown);
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      window.clearTimeout(t);
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = prevOverflow;
      lastFocused.current?.focus?.();
    };
  }, [open, onClose]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 md:hidden" role="dialog" aria-modal="true" aria-label="Navigation">
      {/* Backdrop */}
      <button
        type="button"
        aria-label="Close navigation"
        className="absolute inset-0 bg-slate-900/50"
        onClick={() => onClose(false)}
      />
      {/* Drawer */}
      <div
        ref={drawerRef}
        className="absolute left-0 top-0 bottom-0 w-64 max-w-[85vw] bg-white shadow-xl"
        onClickCapture={() => {
          // Close drawer after selecting a navigation link (not on toggles).
          const target = drawerRef.current;
          window.setTimeout(() => {
            if (target && !target.contains(document.activeElement)) onClose(false);
          }, 0);
        }}
      >
        <button
          ref={closeBtnRef}
          type="button"
          onClick={() => onClose(false)}
          aria-label="Close navigation"
          className="absolute right-2 top-3 z-10 rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-500"
        >
          <svg className="size-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18" /></svg>
        </button>
        <AppSidebar
          collapsed={false}
          onToggle={onToggleSidebar}
          sections={sections}
          user={user}
          currentOrg={currentOrg}
          memberships={memberships}
          onSelectOrg={onSelectOrg}
          onLogout={onLogout}
          pathname={pathname}
        />
      </div>
    </div>
  );
}
