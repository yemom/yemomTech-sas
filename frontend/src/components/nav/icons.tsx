/** Minimal consistent line icons for navigation (24x24, currentColor). No external dependency. */
import type { SVGProps } from "react";

type IconProps = SVGProps<SVGSVGElement>;

function base(props: IconProps) {
  return {
    viewBox: "0 0 24 24",
    fill: "none",
    stroke: "currentColor",
    strokeWidth: 1.8,
    strokeLinecap: "round" as const,
    strokeLinejoin: "round" as const,
    width: 20,
    height: 20,
    "aria-hidden": true,
    ...props,
  };
}

export function LayoutDashboardIcon(p: IconProps) {
  return (<svg {...base(p)}><rect x="3" y="3" width="7" height="9" rx="1.5" /><rect x="14" y="3" width="7" height="5" rx="1.5" /><rect x="14" y="12" width="7" height="9" rx="1.5" /><rect x="3" y="16" width="7" height="5" rx="1.5" /></svg>);
}
export function GlobeIcon(p: IconProps) {
  return (<svg {...base(p)}><circle cx="12" cy="12" r="9" /><path d="M3 12h18M12 3a15 15 0 0 1 0 18M12 3a15 15 0 0 0 0 18" /></svg>);
}
export function CodeIcon(p: IconProps) {
  return (<svg {...base(p)}><path d="m8 7-5 5 5 5M16 7l5 5-5 5M13 4l-2 16" /></svg>);
}
export function UsersIcon(p: IconProps) {
  return (<svg {...base(p)}><circle cx="9" cy="8" r="3.5" /><path d="M2 20a7 7 0 0 1 14 0M16 5a3.5 3.5 0 0 1 0 7M22 20a6 6 0 0 0-4-5.6" /></svg>);
}
export function MegaphoneIcon(p: IconProps) {
  return (<svg {...base(p)}><path d="M3 11v2a1 1 0 0 0 1 1h2l5 4V6L6 10H4a1 1 0 0 0-1 1ZM19 8a5 5 0 0 1 0 8M21 5a8 8 0 0 1 0 14" /></svg>);
}
export function Building2Icon(p: IconProps) {
  return (<svg {...base(p)}><rect x="4" y="3" width="11" height="18" rx="1.5" /><path d="M15 9h5v12h-5M8 7h3M8 11h3M8 15h3M9 21v-3h2v3" /></svg>);
}
export function BarChartIcon(p: IconProps) {
  return (<svg {...base(p)}><path d="M4 20V4M4 20h16M8 16v-5M12 16V8M16 16v-3" /></svg>);
}
export function LineChartIcon(p: IconProps) {
  return (<svg {...base(p)}><path d="M4 19V5M4 19h16M7 15l4-4 3 3 5-6" /></svg>);
}
export function LayoutIcon(p: IconProps) {
  return (<svg {...base(p)}><rect x="3" y="3" width="18" height="18" rx="2" /><path d="M3 9h18M9 9v12" /></svg>);
}
export function TargetIcon(p: IconProps) {
  return (<svg {...base(p)}><circle cx="12" cy="12" r="9" /><circle cx="12" cy="12" r="5" /><circle cx="12" cy="12" r="1.5" /></svg>);
}
export function SparklesIcon(p: IconProps) {
  return (<svg {...base(p)}><path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8L12 3ZM18 15l.7 2 2 .7-2 .7-.7 2-.7-2-2-.7 2-.7.7-2ZM6 4l.5 1.4L8 6l-1.5.6L6 8l-.5-1.4L4 6l1.5-.6L6 4Z" /></svg>);
}
export function CreditCardIcon(p: IconProps) {
  return (<svg {...base(p)}><rect x="3" y="5" width="18" height="14" rx="2" /><path d="M3 10h18M7 15h3" /></svg>);
}
export function UserIcon(p: IconProps) {
  return (<svg {...base(p)}><circle cx="12" cy="8" r="3.5" /><path d="M5 20a7 7 0 0 1 14 0" /></svg>);
}
export function MailIcon(p: IconProps) {
  return (<svg {...base(p)}><rect x="3" y="5" width="18" height="14" rx="2" /><path d="m3 7 9 6 9-6" /></svg>);
}
export function ClipboardIcon(p: IconProps) {
  return (<svg {...base(p)}><rect x="6" y="4" width="12" height="17" rx="1.5" /><path d="M9 4V3a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v1M9 11h6M9 15h6" /></svg>);
}
export function SettingsIcon(p: IconProps) {
  return (<svg {...base(p)}><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1Z" /></svg>);
}
