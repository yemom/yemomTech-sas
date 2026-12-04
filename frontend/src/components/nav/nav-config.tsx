/**
 * Navigation configuration for the YemomBizGrow application shell.
 *
 * Every entry references a real route that exists in src/app/workspace.
 * Items are gated by the existing client-side permission matrix
 * (src/lib/api/permissions.ts), which mirrors backend Permission.java.
 * Hiding a link is a UX hint only — the backend re-authorizes every request,
 * so unauthorized direct URL access remains blocked regardless of the sidebar.
 */
import { can } from "@/lib/api/permissions";
import type { Capability } from "@/lib/api/permissions";
import type { MembershipRole } from "@/lib/api/types";
import {
  BarChartIcon,
  Building2Icon,
  ClipboardIcon,
  CodeIcon,
  CreditCardIcon,
  GlobeIcon,
  LayoutDashboardIcon,
  LayoutIcon,
  LineChartIcon,
  MailIcon,
  MegaphoneIcon,
  SettingsIcon,
  SparklesIcon,
  TargetIcon,
  UserIcon,
  UsersIcon,
} from "@/components/nav/icons";
import type { ReactNode } from "react";

export interface NavItem {
  /** Stable, unique key used for active matching and persistence. */
  key: string;
  /** Display label. */
  label: string;
  /** Application route path (matched against the current pathname). */
  href: string;
  /** Icon rendered beside the label (expanded) or alone (collapsed). */
  icon: ReactNode;
  /**
   * Optional capability required to see this item. When omitted the item is
   * visible to every authenticated role (backend guards still apply).
   */
  capability?: Capability;
  /** Nested child items (rendered as an expandable group). */
  items?: NavItem[];
}

export interface NavGroup {
  key: string;
  label: string;
  items: NavItem[];
}

/** All navigation sections, in display order. */
export const NAVIGATION_SECTIONS: NavGroup[] = [
  {
    key: "workspace",
    label: "WORKSPACE",
    items: [
      {
        key: "overview",
        label: "Overview",
        href: "/workspace",
        icon: <LayoutDashboardIcon />,
        capability: "ORG_VIEW",
      },
    ],
  },
  {
    key: "business",
    label: "BUSINESS MANAGEMENT",
    items: [
      {
        key: "websites",
        label: "Websites",
        href: "/workspace/websites",
        icon: <GlobeIcon />,
        capability: "WEBSITE_VIEW",
      },
      {
        key: "cms",
        label: "CMS",
        href: "/workspace/cms",
        icon: <CodeIcon />,
        capability: "CMS_VIEW",
      },
      {
        key: "crm",
        label: "Leads & CRM",
        href: "/workspace/leads",
        icon: <UsersIcon />,
        capability: "LEAD_MANAGE",
      },
      {
        key: "marketing",
        label: "Campaigns",
        href: "/workspace/campaigns",
        icon: <MegaphoneIcon />,
      },
      {
        key: "agency",
        label: "Agency",
        href: "/workspace/agency",
        icon: <Building2Icon />,
      },
    ],
  },
  {
    key: "analytics",
    label: "ANALYTICS",
    items: [
      {
        key: "reports",
        label: "Reports",
        href: "/workspace/reports",
        icon: <BarChartIcon />,
      },
      {
        key: "analytics",
        label: "Analytics",
        href: "/workspace/analytics",
        icon: <LineChartIcon />,
        capability: "ANALYTICS_VIEW",
      },
      {
        key: "tracking",
        label: "Tracking & GTM",
        href: "/workspace/tracking",
        icon: <LayoutIcon />,
        capability: "TRACKING_VIEW",
      },
      {
        key: "conversions",
        label: "Conversions",
        href: "/workspace/conversions",
        icon: <TargetIcon />,
        capability: "CONVERSION_VIEW",
      },
    ],
  },
  {
    key: "intelligence",
    label: "INTELLIGENCE",
    items: [
      {
        key: "ai",
        label: "AI Insights & Bot",
        href: "/workspace/ai",
        icon: <SparklesIcon />,
      },
    ],
  },
  {
    key: "finance",
    label: "FINANCE",
    items: [
      {
        key: "billing",
        label: "Billing",
        href: "/workspace/billing",
        icon: <CreditCardIcon />,
      },
    ],
  },
  {
    key: "administration",
    label: "ADMINISTRATION",
    items: [
      {
        key: "members",
        label: "Members",
        href: "/workspace/members",
        icon: <UserIcon />,
        capability: "MEMBER_VIEW",
      },
      {
        key: "invitations",
        label: "Invitations",
        href: "/workspace/invitations",
        icon: <MailIcon />,
        capability: "INVITE_MANAGE",
      },
      {
        key: "audit-logs",
        label: "Activity",
        href: "/workspace/audit-logs",
        icon: <ClipboardIcon />,
      },
      {
        key: "settings",
        label: "Settings",
        href: "/workspace/settings",
        icon: <SettingsIcon />,
        capability: "ORG_VIEW",
      },
    ],
  },
];

/**
 * Filter the navigation sections for a given membership role.
 * Items whose capability the role lacks are dropped; empty sections are dropped.
 */
export function filterNavigationForRole(
  sections: NavGroup[],
  role: MembershipRole | null,
): NavGroup[] {
  const canItem = (capability: Capability): boolean => {
    if (!role) return false;
    return can(role, capability);
  };

  return sections
    .map((section) => ({
      ...section,
      items: section.items.filter((item) => {
        if (!item.capability) return true;
        return canItem(item.capability);
      }),
    }))
    .filter((section) => section.items.length > 0);
}
