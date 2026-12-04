"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState } from "react";

import type { NavItem } from "./nav-config";

export interface SidebarNavigationItemProps {
  item: NavItem;
  collapsed: boolean;
  active: boolean;
  onItemClick?: (href: string) => void;
}

function ChevronIcon({ open }: { open: boolean }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className={`size-3.5 shrink-0 transition-transform duration-200 ${open ? "rotate-180" : ""}`} aria-hidden="true">
      <polyline points="6 9 12 15 18 9" />
    </svg>
  );
}

/** Single navigation link. Disclosure is a SIBLING button (no invalid button-inside-link). */
export function SidebarNavigationItem({ item, collapsed, active, onItemClick }: SidebarNavigationItemProps) {
  const pathname = usePathname();
  const [subOpen, setSubOpen] = useState<boolean>(false);

  const isActive = active || pathname === item.href || pathname.startsWith(`${item.href}/`);
  const hasChildren = Boolean(item.items?.length);
  const childActive = (item.items ?? []).some((c) => pathname === c.href || pathname.startsWith(`${c.href}/`));
  // Automatic active-group expansion (controlled, no setState-in-effect).
  const open = subOpen || childActive;

  const linkClass = `flex flex-1 items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition-colors ${
    isActive ? "bg-teal-50 text-teal-700" : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
  } ${collapsed ? "px-2 justify-center" : ""}`;

  return (
    <li className="group relative">
      <div className="flex items-center gap-0.5">
        <Link
          href={item.href}
          onClick={() => onItemClick?.(item.href)}
          className={linkClass}
          aria-current={isActive ? "page" : undefined}
          aria-label={item.label}
          title={collapsed ? item.label : undefined}
        >
          {item.icon}
          {!collapsed && <span className="truncate min-w-0">{item.label}</span>}
        </Link>

        {hasChildren && !collapsed && (
          <button
            type="button"
            onClick={() => setSubOpen((p) => !p)}
            aria-label={open ? `Collapse ${item.label}` : `Expand ${item.label}`}
            aria-expanded={open}
            className="rounded-lg p-2 text-slate-400 hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-500"
          >
            <ChevronIcon open={open} />
          </button>
        )}
      </div>

      {hasChildren && !collapsed && open && (
        <ul className="mt-1 space-y-0.5 px-2">
          {(item.items ?? []).map((child) => {
            const childMatch = pathname === child.href || pathname.startsWith(`${child.href}/`);
            return (
              <li key={child.href}>
                <Link
                  href={child.href}
                  onClick={() => onItemClick?.(child.href)}
                  className={`flex items-center gap-2 rounded-lg px-3 py-2 text-xs transition-colors ${childMatch ? "bg-teal-50 text-teal-700" : "text-slate-500 hover:bg-slate-100 hover:text-slate-900"}`}
                  aria-current={childMatch ? "page" : undefined}
                >
                  {child.icon}
                  <span className="truncate min-w-0">{child.label}</span>
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </li>
  );
}
