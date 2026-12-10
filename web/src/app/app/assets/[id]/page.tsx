"use client";

import { useParams } from "next/navigation";
import { ActionButton, Async, DataTable, FormDialog, KeyValues, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { DOCUMENT_TYPES, MAINTENANCE_STATUSES, MAINTENANCE_TYPES } from "@/lib/constants";
import { date, dateTime, label, money, number, pct, todayIST } from "@/lib/format";
import { useBusinessOptions, useDocumentOptions } from "@/lib/lookups";
import { assetFields, type Asset } from "@/lib/forms/assets";

type Maint = { id: string; maintenanceType: string; description?: string; maintenanceDate: string; cost?: number; serviceProvider?: string; nextMaintenanceDate?: string; status: string };
type Resv = { id: string; bookingId?: string; startTime: string; endTime: string; quantityReserved: number; status: string; reason?: string };
type ADoc = { id: string; documentId: string; documentType: string; documentNumber?: string; issueDate?: string; expiryDate?: string };
type Util = { bookings: number; usedUnitHours: number; availableUnitHours: number; utilizationPercent: number; from: string; to: string };

export default function AssetDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { hasRole } = useAuth();
  const canEdit = hasRole("ADMIN", "SUPER_ADMIN");
  const a = useFetch<Asset>(`/api/assets/${id}`);
  const m = useFetch<Maint[]>(`/api/assets/${id}/maintenance`);
  const r = useFetch<Resv[]>(`/api/assets/${id}/reservations`);
  const d = useFetch<ADoc[]>(`/api/assets/${id}/documents`);
  const u = useFetch<Util>(`/api/assets/${id}/utilization`);
  const biz = useBusinessOptions();
  const docs = useDocumentOptions(undefined, canEdit);

  return (
    <Async q={a} rows={8}>
      {(asset) => (
        <>
          <PageHeader
            title={asset.assetName}
            description={<>{asset.assetCode} · {label(asset.assetCategory)} · <StatusBadge value={asset.status} /></>}
            actions={
              canEdit && (
                <>
                  <FormDialog title="Edit asset" trigger="Edit" triggerVariant="outline" fields={assetFields(biz, [], asset)} onSubmit={(v) => api.put(`/api/assets/${id}`, v)} onDone={a.reload} />
                  <FormDialog
                    title="Block availability"
                    description="Blocks units for repairs or private use so customers cannot book them. Times are IST."
                    trigger="Block dates"
                    triggerVariant="outline"
                    fields={[
                      { name: "start", label: "From", type: "datetime", required: true },
                      { name: "end", label: "To", type: "datetime", required: true },
                      { name: "quantity", label: "Units", type: "number", defaultValue: asset.totalQuantity },
                      { name: "reason", label: "Reason", required: true },
                    ]}
                    onSubmit={(v) => api.post(`/api/assets/${id}/blocks`, v)}
                    onDone={r.reload}
                  />
                </>
              )
            }
          />
          <div className="space-y-6">
            <div className="grid gap-6 lg:grid-cols-[2fr_1fr]">
              <Section title="Details">
                <KeyValues
                  cols={3}
                  items={[
                    ["Quantity", asset.totalQuantity],
                    ["Registration", asset.registrationNumber],
                    ["Condition", label(asset.currentCondition)],
                    ["Ownership", label(asset.ownershipType)],
                    ["Legal owner", asset.legalOwner],
                    ["Purchase date", date(asset.purchaseDate)],
                    ["Purchase price", money(asset.purchasePrice)],
                    ["Accumulated depreciation", money(asset.accumulatedDepreciation)],
                    ["Book value", money(asset.bookValue)],
                    ["Useful life", asset.usefulLifeMonths ? `${asset.usefulLifeMonths} months` : "—"],
                    ["Insurance policy", asset.insurancePolicyNumber],
                    ["Insurance expiry", date(asset.insuranceExpiry)],
                  ]}
                />
              </Section>
              <Section title="Utilisation (last 30 days)">
                <Async q={u}>
                  {(x) => (
                    <KeyValues cols={1} items={[["Utilisation", pct(x.utilizationPercent)], ["Bookings", x.bookings], ["Unit-hours used", `${number(x.usedUnitHours)} of ${number(x.availableUnitHours)}`]]} />
                  )}
                </Async>
              </Section>
            </div>
            <Section
              title="Maintenance"
              actions={
                canEdit && (
                  <FormDialog
                    title="Log maintenance"
                    trigger="Add maintenance"
                    triggerSize="sm"
                    fields={[
                      { name: "maintenanceType", label: "Type", type: "select", options: MAINTENANCE_TYPES, required: true },
                      { name: "description", label: "Description", type: "textarea" },
                      { name: "maintenanceDate", label: "Date", type: "date", defaultValue: todayIST(), required: true },
                      { name: "cost", label: "Cost (₹)", type: "number" },
                      { name: "serviceProvider", label: "Service provider" },
                      { name: "nextMaintenanceDate", label: "Next maintenance", type: "date" },
                      { name: "status", label: "Status", type: "select", options: MAINTENANCE_STATUSES, defaultValue: "SCHEDULED" },
                    ]}
                    onSubmit={(v) => api.post(`/api/assets/${id}/maintenance`, v)}
                    onDone={() => {
                      m.reload();
                      a.reload();
                    }}
                  />
                )
              }
            >
              <Async q={m}>
                {(rows) => (
                  <DataTable
                    rows={rows}
                    searchable={false}
                    empty="No maintenance logged."
                    columns={[
                      { key: "maintenanceDate", header: "Date", render: (x) => date(x.maintenanceDate) },
                      { key: "maintenanceType", header: "Type", render: (x) => label(x.maintenanceType) },
                      { key: "description", header: "Description", render: (x) => x.description ?? "" },
                      { key: "cost", header: "Cost", align: "right", render: (x) => money(x.cost) },
                      { key: "status", header: "Status", render: (x) => <StatusBadge value={x.status} /> },
                    ]}
                    actions={
                      canEdit
                        ? (x) =>
                            ["SCHEDULED", "IN_PROGRESS"].includes(x.status) ? (
                              <>
                                {x.status === "SCHEDULED" && <ActionButton run={() => api.put(`/api/assets/maintenance/${x.id}/status`, { status: "IN_PROGRESS" })} onDone={() => { m.reload(); a.reload(); }}>Start</ActionButton>}
                                <ActionButton run={() => api.put(`/api/assets/maintenance/${x.id}/status`, { status: "COMPLETED" })} onDone={() => { m.reload(); a.reload(); }}>Complete</ActionButton>
                                <ActionButton variant="destructive" run={() => api.put(`/api/assets/maintenance/${x.id}/status`, { status: "CANCELLED" })} onDone={() => { m.reload(); a.reload(); }}>Cancel</ActionButton>
                              </>
                            ) : null
                        : undefined
                    }
                  />
                )}
              </Async>
            </Section>
            <div className="grid gap-6 lg:grid-cols-2">
              <Section title="Reservations & blocks">
                <Async q={r}>
                  {(rows) => (
                    <DataTable
                      rows={rows}
                      searchable={false}
                      pageSize={8}
                      empty="No reservations."
                      columns={[
                        { key: "startTime", header: "From", render: (x) => dateTime(x.startTime) },
                        { key: "endTime", header: "To", render: (x) => dateTime(x.endTime) },
                        { key: "quantityReserved", header: "Units", align: "right" },
                        { key: "status", header: "Type", render: (x) => <StatusBadge value={x.status} /> },
                      ]}
                    />
                  )}
                </Async>
              </Section>
              <Section
                title="Legal documents"
                actions={
                  canEdit && (
                    <FormDialog
                      title="Link a document"
                      description="Upload the file in Documents first, then link it here."
                      trigger="Link document"
                      triggerSize="sm"
                      fields={[
                        { name: "documentId", label: "Document", type: "select", options: docs, required: true, raw: true },
                        { name: "documentType", label: "Type", type: "select", options: DOCUMENT_TYPES, required: true },
                        { name: "documentNumber", label: "Document number" },
                        { name: "issueDate", label: "Issue date", type: "date" },
                        { name: "expiryDate", label: "Expiry date", type: "date" },
                      ]}
                      onSubmit={(v) => api.post(`/api/assets/${id}/documents`, v)}
                      onDone={d.reload}
                    />
                  )
                }
              >
                <Async q={d}>
                  {(rows) => (
                    <DataTable
                      rows={rows}
                      searchable={false}
                      empty="No documents linked."
                      columns={[
                        { key: "documentType", header: "Type", render: (x) => label(x.documentType) },
                        { key: "documentNumber", header: "Number", render: (x) => x.documentNumber ?? "—" },
                        { key: "expiryDate", header: "Expires", render: (x) => date(x.expiryDate) },
                      ]}
                    />
                  )}
                </Async>
              </Section>
            </div>
          </div>
        </>
      )}
    </Async>
  );
}
