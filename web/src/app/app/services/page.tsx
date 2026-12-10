"use client";

import Link from "next/link";
import { Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, useFetch, type FieldDef } from "@/components/kit";
import { api } from "@/lib/api";
import { CoverPhoto, PhotoEditor } from "@/components/photos";
import { useAuth } from "@/lib/auth";
import { PRICING_TYPES } from "@/lib/constants";
import { label } from "@/lib/format";
import { useAssetOptions, useBusinessOptions } from "@/lib/lookups";
import type { ServiceView } from "@/lib/types";

const RATE_FIELD: Record<string, string> = {
  HOURLY: "hourlyRate", HALF_DAY: "halfDayRate", FULL_DAY: "fullDayRate", PER_TRIP: "tripRate", PER_EVENT: "eventRate", PER_QUANTITY: "unitRate",
};

function serviceFields(biz: { value: string; label: string }[], assets: { value: string; label: string }[], s?: ServiceView): FieldDef[] {
  const rate = (t: string) => (s as Record<string, unknown> | undefined)?.[RATE_FIELD[t]] as number | undefined;
  return [
    { name: "businessId", label: "Business", type: "select", options: biz, required: true, defaultValue: s?.businessId },
    { name: "serviceName", label: "Service name", required: true, defaultValue: s?.serviceName },
    { name: "description", label: "Description", type: "textarea", defaultValue: s?.description },
    { name: "pricingType", label: "Pricing model", type: "select", options: PRICING_TYPES, required: true, defaultValue: s?.pricingType },
    ...Object.entries(RATE_FIELD).map(([t, f]) => ({
      name: f, label: `${label(t)} rate (₹)`, type: "number" as const, defaultValue: rate(t) ?? "", required: true,
      showIf: (v: Record<string, unknown>) => v.pricingType === t,
    })),
    { name: "customPricingNote", label: "Custom pricing note", type: "textarea", defaultValue: s?.customPricingNote, showIf: (v) => v.pricingType === "CUSTOM", help: "Customers request a quote; an admin sets the price." },
    { name: "minQuantity", label: "Minimum quantity", type: "number", defaultValue: s?.minQuantity ?? 1 },
    { name: "unitLabel", label: "Unit label", defaultValue: s?.unitLabel ?? "unit", placeholder: "e.g. plate, chair, trip" },
    { name: "status", label: "Status", type: "select", options: ["ACTIVE", "INACTIVE"], defaultValue: s?.status ?? "ACTIVE" },
    { name: "assetId", label: "Required asset (for availability)", type: "select", options: assets, defaultValue: s?.assets[0]?.assetId, raw: true },
    { name: "assetQty", label: "Asset units per booking unit", type: "number", defaultValue: s?.assets[0]?.quantityRequired ?? 1, showIf: (v) => !!v.assetId },
  ];
}

function toRequest(v: Record<string, unknown>) {
  const { assetId, assetQty, ...rest } = v;
  return { ...rest, assets: assetId ? [{ assetId, quantityRequired: Number(assetQty) || 1 }] : [] };
}

export default function ServicesAdminPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole("ADMIN", "SUPER_ADMIN");
  const q = useFetch<ServiceView[]>("/api/services");
  const biz = useBusinessOptions();
  const assets = useAssetOptions();

  return (
    <>
      <PageHeader
        title="Services & pricing"
        description="Seven pricing models: hourly, half-day, full-day, per trip, per event, per quantity and custom quote. Linking an asset makes the calendar block overbooking."
        actions={canEdit && <FormDialog title="New service" trigger="Add service" fields={serviceFields(biz, assets)} onSubmit={(v) => api.post("/api/services", toRequest(v))} onDone={q.reload} />}
      />
      <Section>
        <Async q={q}>
          {(rows) => (
            <DataTable
              rows={rows}
              columns={[
                { key: "serviceName", header: "Service", render: (s) => (
                  <Link href={`/services/${s.id}`} className="flex items-center gap-3 font-medium hover:underline">
                    <CoverPhoto photo={s.images?.[0]} className="size-10 shrink-0 rounded-xl" />
                    {s.serviceName}
                  </Link>
                ) },
                { key: "businessName", header: "Business" },
                { key: "pricingType", header: "Model", render: (s) => label(s.pricingType) },
                { key: "priceLabel", header: "Price" },
                { key: "assets", header: "Asset", render: (s) => s.assets.map((a) => `${a.assetName} (${a.totalQuantity})`).join(", ") || "—" },
                { key: "status", header: "Status", render: (s) => <StatusBadge value={s.status} /> },
              ]}
              actions={
                canEdit
                  ? (s) => (
                      <>
                        <FormDialog title={`Edit ${s.serviceName}`} trigger="Edit" triggerVariant="outline" triggerSize="xs" fields={serviceFields(biz, assets, s)} onSubmit={(v) => api.put(`/api/services/${s.id}`, toRequest(v))} onDone={q.reload} />
                        <PhotoEditor name={s.serviceName} photos={s.images} endpoint={`/api/services/${s.id}/images`} onDone={q.reload} />
                      </>
                    )
                  : undefined
              }
            />
          )}
        </Async>
      </Section>
    </>
  );
}
