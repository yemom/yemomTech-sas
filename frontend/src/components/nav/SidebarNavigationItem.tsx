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

function ChevronIcon({ direction, className }: { direction: "up" | "down"; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className={`size-3.5 shrink-0 transition-transform duration-200 ${className ?? ""}`} aria-hidden="true">
      {direction === "up" ? <polyline points="18 15 12 9 6 15" /> : <polyline points="6 9 12 15 18 9" />}
    </svg>
  );
}

export function SidebarNavigationItem({ item, collapsed, active, onItemClick }: SidebarNavigationItemProps) {
  const pathname = usePathname();
  const [subOpen, setSubOpen] = useState<boolean>(false);

  const isActive = active || pathname === item.href || pathname.startsWith(`${item.href}/`);
  const hasChildren = Boolean(item.items?.length);

  return (
    <li className="group relative">
      <Link
        href={item.href}
        onClick={() => onItemClick?.(item.href)}
        className={`flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition-colors ${
          isActive ? "bg-teal-50 text-teal-700" : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
        } ${collapsed ? "px-2 justify-center" : ""}`}
        aria-current={isActive ? "page" : undefined}
        aria-label={item.label}
        title={collapsed ? item.label : undefined}
      >
        {item.icon}
        {!collapsed && <span className="truncate min-w-0">{item.label}</span>}
        {hasChildren && !collapsed && (
          <button
            type="button"
            onClick={(e) => { e.preventDefault(); e.stopPropagation(); setSubOpen((p) => !p); }}
            aria-label={subOpen ? `Collapse ${item.label}` : `Expand ${item.label}`}
            aria-expanded={subOpen}
            className="ml-auto rounded p-0.5 hover:bg-slate-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-500"
          >
            <ChevronIcon direction={subOpen ? "up" : "down"} className="text-slate-400" />
          </button>
        )}
      </Link>

      {hasChildren && !collapsed && subOpen && (
        <ul className="mt-1 space-y-0.5 px-2">
          {(item.items ?? []).map((child) => {
            const childActive = pathname === child.href || pathname.startsWith(`${child.href}/`);
            return (
              <li key={child.href}>
                <Link
                  href={child.href}
                  onClick={() => onItemClick?.(child.href)}
                  className={`flex items-center gap-2 rounded-lg px-3 py-2 text-xs transition-colors ${childActive ? "bg-teal-50 text-teal-700" : "text-slate-500 hover:bg-slate-100 hover:text-slate-900"}`}
                  aria-current={childActive ? "page" : undefined}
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
