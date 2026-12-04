"use client";

import { usePathname } from "next/navigation";
import { useMemo } from "react";
import { SidebarNavigationItem } from "./SidebarNavigationItem";
import type { NavGroup, NavItem } from "./nav-config";

/**
 * Renders the navigation sections. Each section shows its label (expanded)
 * and the items beneath it. The active item is highlighted by matching the
 * current pathname against each item's href.
 */
export interface SidebarNavigationProps {
  sections: NavGroup[];
  collapsed: boolean;
  onItemClick: (href: string) => void;
}

export function SidebarNavigation({
  sections,
  collapsed,
  onItemClick,
}: SidebarNavigationProps) {
  const pathname = usePathname();

  const activeHref = useMemo(() => {
    // Find the most specific matching item: exact match first, then longest
    // prefix match, so nested routes highlight their parent correctly.
    let best: NavItem | null = null;
    for (const section of sections) {
      for (const item of section.items) {
        const matches =
          pathname === item.href || pathname.startsWith(`${item.href}/`);
        if (!matches) continue;
        if (!best || item.href.length > best.href.length) best = item;
        // Also include nested children.
        for (const child of item.items ?? []) {
          const childMatches =
            pathname === child.href || pathname.startsWith(`${child.href}/`);
          if (childMatches && (!best || child.href.length > best.href.length)) {
            best = child;
          }
        }
      }
    }
    return best;
  }, [pathname, sections]);

  return (
    <nav className="flex-1 overflow-y-auto">
      <div className="py-2">
        {sections.map((section) => (
          <div key={section.key} className="px-2 mb-2">
            {!collapsed && section.label && (
              <h3
                className="px-3 mb-2 text-xs font-semibold tracking-wider text-slate-400 uppercase"
              >
                {section.label}
              </h3>
            )}
            <ul className="space-y-0.5">
              {section.items.map((item) => {
                const active =
                  activeHref !== null &&
                  (item.href === activeHref.href ||
                    activeHref.href.startsWith(`${item.href}/`));
                return (
                  <SidebarNavigationItem
                    key={item.key}
                    item={item}
                    collapsed={collapsed}
                    active={active}
                    onItemClick={onItemClick}
                  />
                );
              })}
            </ul>
          </div>
        ))}
      </div>
    </nav>
  );
}
