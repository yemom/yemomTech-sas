"use client";

import Link from "next/link";

import { useMemo } from "react";
import type { NavGroup } from "./nav-config";

/**
 * Breadcrumb trail showing the current page hierarchy. It is derived from the
 * navigation configuration and the current pathname, so it stays accurate
 * without hardcoding per-page titles. The last entry is the current page and
 * is not linked.
 */
export interface BreadcrumbNavigationProps {
  pathname: string;
  sections: NavGroup[];
}



export function BreadcrumbNavigation({
  pathname,
  sections,
}: BreadcrumbNavigationProps) {
  const crumbs = useMemo(() => {
    const trail: { label: string; href: string }[] = [];

    // The dashboard is the root of the workspace.
    const dashboardItem = sections.find((s) =>
      s.items.some((i) => i.href === "/workspace"),
    )?.items.find((i) => i.href === "/workspace");
    if (dashboardItem) {
      trail.push({ label: dashboardItem.label, href: "/workspace" });
    }

    // Walk each section/item to find the deepest match for the pathname.
    let best: { label: string; href: string } | null = null;
    for (const section of sections) {
      for (const item of section.items) {
        const matches =
          pathname === item.href || pathname.startsWith(`${item.href}/`);
        if (!matches) continue;
        if (!best || item.href.length > best.href.length) {
          best = { label: item.label, href: item.href };
        }
        for (const child of item.items ?? []) {
          const childMatches =
            pathname === child.href || pathname.startsWith(`${child.href}/`);
          if (childMatches && (!best || child.href.length > best.href.length)) {
            best = { label: child.label, href: child.href };
          }
        }
      }
    }

    if (best && best.href !== "/workspace") {
      trail.push(best);
    }

    // Deduplicate and limit depth.
    const unique: { label: string; href: string }[] = [];
    const seen = new Set<string>();
    for (const crumb of trail) {
      if (!seen.has(crumb.href)) {
        seen.add(crumb.href);
        unique.push(crumb);
      }
    }
    return unique;
  }, [pathname, sections]);

  if (crumbs.length <= 1) return null;

  return (
    <nav
      className="flex flex-wrap items-center gap-1 text-xs text-slate-500"
      aria-label="Breadcrumb"
    >
      {crumbs.map((crumb, index) => {
        const isLast = index === crumbs.length - 1;
        return (
          <div
            key={crumb.href}
            className="flex items-center gap-1"
            aria-hidden={!isLast}
          >
            {!isLast && <span className="text-slate-400">/</span>}
            <Link
              href={crumb.href}
              className={`text-sm font-medium transition-colors ${
                isLast
                  ? "text-slate-900"
                  : "text-teal-700 hover:text-teal-800"
              }`}
              aria-current={isLast ? "page" : undefined}
            >
              {crumb.label}
            </Link>
          </div>
        );
      })}
    </nav>
  );
}
