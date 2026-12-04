"use client";

import { useEffect, useRef, useState } from "react";

export interface SidebarFooterProps {
  user: { firstName: string; lastName: string; email: string } | null;
  currentOrg: { name: string; role: string } | null;
  onLogout: () => void;
  collapsed: boolean;
}

/** User identity + account menu + logout. No fake data. Preserves accessible menu semantics. */
export function SidebarFooter({ user, currentOrg, onLogout, collapsed }: SidebarFooterProps) {
  const initials = user ? `${user.firstName?.[0] ?? ""}${user.lastName?.[0] ?? ""}`.toUpperCase() : "?";
  const [menuOpen, setMenuOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    function onDoc(e: MouseEvent) {
      if (ref.current && !ref.current.contains(e.target as Node)) setMenuOpen(false);
    }
    document.addEventListener("mousedown", onDoc);
    return () => document.removeEventListener("mousedown", onDoc);
  }, []);

  return (
    <div className="border-t border-slate-200 p-2" ref={ref}>
      <div className="relative">
        <button
          type="button"
          onClick={() => setMenuOpen((o) => !o)}
          aria-expanded={menuOpen}
          aria-haspopup="menu"
          aria-label="Account menu"
          className={`flex w-full items-center gap-2 rounded-lg px-2 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-500 ${collapsed ? "justify-center" : ""}`}
        >
          <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-teal-700 text-xs font-semibold text-white" aria-hidden="true">{initials}</span>
          {!collapsed && (
            <span className="min-w-0 flex-1 text-left">
              <span className="block truncate text-sm font-medium text-slate-900">{user ? `${user.firstName} ${user.lastName}`.trim() : "Guest"}</span>
              <span className="block truncate text-xs text-slate-500">{user?.email ?? ""}</span>
              {currentOrg && <span className="block truncate text-[11px] text-slate-400">{currentOrg.name}</span>}
            </span>
          )}
        </button>

        {menuOpen && (
          <div role="menu" className="absolute bottom-full left-2 right-2 mb-1 rounded-lg bg-white p-1 shadow-lg ring-1 ring-slate-200">
            <div className="px-3 py-2">
              <p className="truncate text-sm font-medium text-slate-900">{user ? `${user.firstName} ${user.lastName}`.trim() : "Guest"}</p>
              <p className="truncate text-xs text-slate-500">{user?.email ?? ""}</p>
            </div>
            <div className="border-t border-slate-100 p-1">
              <button
                type="button"

                aria-label="Sign out"
                onClick={() => { setMenuOpen(false); void onLogout(); }}
                className="w-full rounded-md px-3 py-2 text-left text-sm font-medium text-slate-600 hover:bg-slate-50"
              >
                Sign out
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
