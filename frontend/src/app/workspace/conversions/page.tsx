"use client";

import { useState } from "react";
import { WorkspaceShell } from "@/components/workspace-shell";
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorCallout,
  Input,
  PageLoader,
  Select,
} from "@/components/ui";
import {
  useCampaigns,
  useConversionEvents,
  useConversionFunnel,
  useConversionSummary,
  useRecordServerConversion,
} from "@/lib/api/hooks";
import { can } from "@/lib/api/permissions";
import type { TrackingEventType } from "@/lib/api/types";
import { useAuth } from "@/lib/auth/auth-context";

const EVENT_TYPES: TrackingEventType[] = [
  "FORM_SUBMIT",
  "PHONE_CLICK",
  "WHATSAPP_CLICK",
  "SIGNUP",
  "PURCHASE",
  "QUALIFIED_LEAD",
  "PAGE_VIEW",
  "CUSTOM",
];

export default function ConversionsPage() {
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId;
  const canManage = currentOrg
    ? can(currentOrg.role, "CONVERSION_MANAGE")
    : false;

  const [days, setDays] = useState(30);
  const [filterType, setFilterType] = useState<TrackingEventType | "">("");

  const summaryQuery = useConversionSummary(orgId, days);
  const funnelQuery = useConversionFunnel(orgId, days);
  const eventsQuery = useConversionEvents(orgId, filterType || undefined, 0);
  const campaignsQuery = useCampaigns(orgId ?? "", undefined, 0, 50);
  const recordMutation = useRecordServerConversion(orgId ?? "");

  const [eventId, setEventId] = useState(() => `srv-${Date.now()}`);
  const [eventType, setEventType] = useState<TrackingEventType>("PURCHASE");
  const [utmCampaign, setUtmCampaign] = useState("");
  const [valueEtb, setValueEtb] = useState("1500");
  const [ingestFeedback, setIngestFeedback] = useState<string | null>(null);

  const summary = summaryQuery.data;
  const funnel = funnelQuery.data;
  const events = eventsQuery.data?.content ?? [];
  const campaigns = campaignsQuery.data?.content ?? [];

  const handleRecordEvent = async (e: React.FormEvent) => {
    e.preventDefault();
    setIngestFeedback(null);
    try {
      const res = await recordMutation.mutateAsync({
        eventId: eventId.trim(),
        eventType,
        eventName: eventType.toLowerCase(),
        utmCampaign: utmCampaign || undefined,
        valueEtb: valueEtb ? Number(valueEtb) : undefined,
        currency: "ETB",
      });
      setIngestFeedback(
        `Recorded ${res.eventType} (${res.eventId}) — submit the same eventId again to verify deduplication.`,
      );
    } catch (err) {
      setIngestFeedback(
        err instanceof Error ? err.message : "Failed to record event",
      );
    }
  };

  return (
    <WorkspaceShell>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">
            Conversion Tracking &amp; Attribution
          </h1>
          <p className="mt-1 text-sm text-slate-500">
            End-to-end conversion measurement across forms, phone/WhatsApp
            clicks, signups, purchases, and campaign attribution.
          </p>
        </div>
        <Select
          value={String(days)}
          onChange={(e) => setDays(Number(e.target.value))}
          className="w-40"
        >
          <option value="7">Last 7 days</option>
          <option value="30">Last 30 days</option>
          <option value="90">Last 90 days</option>
        </Select>
      </div>

      {summaryQuery.isLoading ? (
        <PageLoader label="Loading conversion summary…" />
      ) : summaryQuery.error ? (
        <ErrorCallout
          message={
            summaryQuery.error instanceof Error
              ? summaryQuery.error.message
              : "Failed to load conversion summary"
          }
        />
      ) : summary ? (
        <div className="mb-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Card>
            <p className="text-xs font-medium text-slate-500">
              Total Conversions
            </p>
            <p className="mt-1 text-2xl font-bold text-slate-900">
              {summary.totalConversions.toLocaleString()}
            </p>
            <p className="mt-1 text-xs text-slate-500">
              Out of {summary.totalEvents.toLocaleString()} tracked events
            </p>
          </Card>

          <Card>
            <p className="text-xs font-medium text-slate-500">
              Form &amp; Signup Actions
            </p>
            <p className="mt-1 text-2xl font-bold text-teal-700">
              {(summary.formSubmits + summary.signups).toLocaleString()}
            </p>
            <p className="mt-1 text-xs text-slate-500">
              {summary.formSubmits} forms · {summary.signups} signups
            </p>
          </Card>

          <Card>
            <p className="text-xs font-medium text-slate-500">
              Phone &amp; WhatsApp Clicks
            </p>
            <p className="mt-1 text-2xl font-bold text-slate-900">
              {(summary.phoneClicks + summary.whatsappClicks).toLocaleString()}
            </p>
            <p className="mt-1 text-xs text-slate-500">
              {summary.phoneClicks} calls · {summary.whatsappClicks} WhatsApp
            </p>
          </Card>

          <Card>
            <p className="text-xs font-medium text-slate-500">
              Attributed Value (ETB)
            </p>
            <p className="mt-1 text-2xl font-bold text-emerald-700">
              {Number(summary.totalConversionValueEtb).toLocaleString()} ETB
            </p>
            <p className="mt-1 text-xs text-slate-500">
              {summary.purchases} purchases · {summary.qualifiedLeads} qualified
            </p>
          </Card>
        </div>
      ) : null}

      <div className="mb-6 grid gap-6 lg:grid-cols-2">
        <Card>
          <h2 className="mb-4 text-base font-semibold text-slate-900">
            Conversion Funnel ({days}d)
          </h2>
          {funnelQuery.isLoading ? (
            <PageLoader label="Loading funnel…" />
          ) : funnel ? (
            <div className="space-y-3">
              {funnel.stages.map((st) => (
                <div key={st.stage} className="space-y-1">
                  <div className="flex justify-between text-sm">
                    <span className="font-medium text-slate-800">
                      {st.stage}
                    </span>
                    <span className="text-slate-600">
                      {st.count.toLocaleString()} ({st.conversionRateFromPrevious}
                      %)
                    </span>
                  </div>
                  <div className="h-2.5 w-full overflow-hidden rounded-full bg-slate-100">
                    <div
                      className="h-full rounded-full bg-teal-600"
                      style={{
                        width: `${Math.min(100, Math.max(4, st.conversionRateFromPrevious))}%`,
                      }}
                    />
                  </div>
                </div>
              ))}
            </div>
          ) : null}
        </Card>

        <Card>
          <h2 className="mb-4 text-base font-semibold text-slate-900">
            Campaign Attribution Breakdown
          </h2>
          {!summary || summary.byCampaign.length === 0 ? (
            <EmptyState
              title="No campaign-attributed conversions yet"
              description="Conversions carrying a utm_campaign matching your marketing campaigns will appear here."
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-slate-200 text-xs text-slate-500">
                    <th className="py-2">Campaign</th>
                    <th className="py-2">UTM</th>
                    <th className="py-2 text-right">Conversions</th>
                    <th className="py-2 text-right">Value (ETB)</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {summary.byCampaign.map((c) => (
                    <tr key={c.campaignId}>
                      <td className="py-2 font-medium text-slate-900">
                        {c.campaignName}
                      </td>
                      <td className="py-2 font-mono text-xs text-slate-500">
                        {c.utmCampaign ?? "-"}
                      </td>
                      <td className="py-2 text-right">{c.conversionsCount}</td>
                      <td className="py-2 text-right font-medium text-emerald-700">
                        {Number(c.totalValueEtb).toLocaleString()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      </div>

      <div className="grid gap-6 lg:grid-cols-3">
        {canManage && (
          <Card className="lg:col-span-1">
            <h2 className="mb-4 text-base font-semibold text-slate-900">
              Record Server Conversion
            </h2>
            <form onSubmit={handleRecordEvent} className="space-y-3">
              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700">
                  Deduplication Event ID *
                </label>
                <div className="flex gap-2">
                  <Input
                    value={eventId}
                    onChange={(e) => setEventId(e.target.value)}
                    required
                  />
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => setEventId(`srv-${Date.now()}`)}
                  >
                    New
                  </Button>
                </div>
              </div>

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700">
                  Event Type
                </label>
                <Select
                  value={eventType}
                  onChange={(e) =>
                    setEventType(e.target.value as TrackingEventType)
                  }
                >
                  {EVENT_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {t}
                    </option>
                  ))}
                </Select>
              </div>

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700">
                  UTM Campaign (optional)
                </label>
                <Select
                  value={utmCampaign}
                  onChange={(e) => setUtmCampaign(e.target.value)}
                >
                  <option value="">None / Direct</option>
                  {campaigns
                    .filter((c) => Boolean(c.utmCampaign))
                    .map((c) => (
                      <option key={c.id} value={c.utmCampaign ?? ""}>
                        {c.name} ({c.utmCampaign})
                      </option>
                    ))}
                </Select>
              </div>

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700">
                  Value (ETB)
                </label>
                <Input
                  type="number"
                  min="0"
                  step="0.01"
                  value={valueEtb}
                  onChange={(e) => setValueEtb(e.target.value)}
                />
              </div>

              <Button
                type="submit"
                className="w-full"
                disabled={recordMutation.isPending}
              >
                {recordMutation.isPending ? "Recording…" : "Record Event"}
              </Button>

              {ingestFeedback && (
                <p className="rounded bg-slate-100 p-2 text-xs text-slate-700">
                  {ingestFeedback}
                </p>
              )}
            </form>
          </Card>
        )}

        <Card className={canManage ? "lg:col-span-2" : "lg:col-span-3"}>
          <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-slate-900">
              Recent Conversion Events
            </h2>
            <Select
              value={filterType}
              onChange={(e) =>
                setFilterType(e.target.value as TrackingEventType | "")
              }
              className="w-48"
            >
              <option value="">All event types</option>
              {EVENT_TYPES.map((t) => (
                <option key={t} value={t}>
                  {t}
                </option>
              ))}
            </Select>
          </div>
          {eventsQuery.isLoading ? (
            <PageLoader label="Loading events…" />
          ) : events.length === 0 ? (
            <EmptyState
              title="No conversion events recorded yet"
              description="Events sent via GTM or server-side conversion APIs will appear here."
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-slate-200 text-xs text-slate-500">
                    <th className="py-2">Type</th>
                    <th className="py-2">Event ID</th>
                    <th className="py-2">UTM</th>
                    <th className="py-2 text-right">Value</th>
                    <th className="py-2 text-right">Received</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {events.map((ev) => (
                    <tr key={ev.id}>
                      <td className="py-2">
                        <Badge status="ACTIVE">{ev.eventType}</Badge>
                      </td>
                      <td className="py-2 font-mono text-xs text-slate-600">
                        {ev.eventId}
                      </td>
                      <td className="py-2 text-xs text-slate-600">
                        {ev.utmCampaign ?? ev.utmSource ?? "direct"}
                      </td>
                      <td className="py-2 text-right">
                        {ev.valueEtb != null
                          ? `${Number(ev.valueEtb).toLocaleString()} ${ev.currency ?? "ETB"}`
                          : "-"}
                      </td>
                      <td className="py-2 text-right text-xs text-slate-500">
                        {new Date(ev.receivedAt).toLocaleString()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      </div>
    </WorkspaceShell>
  );
}
