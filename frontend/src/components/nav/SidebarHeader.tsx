"use client";

import Link from "next/link";

export interface SidebarHeaderProps {
  collapsed: boolean;
  onToggle: () => void;
}

/** Brand + collapse/expand control. */
export function SidebarHeader({ collapsed, onToggle }: SidebarHeaderProps) {
  return (
    <div className="flex h-14 items-center justify-between border-b border-slate-200 px-3">
      {!collapsed && (
        <Link href="/workspace" className="flex items-center gap-2 font-bold tracking-tight text-teal-800">
          <span className="flex size-7 items-center justify-center rounded-md bg-teal-700 text-sm font-bold text-white">B</span>
          <span>Biz<span className="text-slate-900">Grow</span></span>
        </Link>
      )}
      <button
        type="button"
        onClick={onToggle}
        aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
        aria-expanded={!collapsed}
        className={`rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 hover:text-slate-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-500 ${collapsed ? "mx-auto" : ""}`}
      >
        <svg className="size-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
          <rect x="3" y="4" width="18" height="16" rx="2" />
          <path d="M9 4v16" />
        </svg>
      </button>
    </div>
  );
}
