"use client";

import Link from "next/link";
import { Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { assetFields, type Asset } from "@/lib/forms/assets";
import { api, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { date, label, money } from "@/lib/format";
import { useBusinessOptions } from "@/lib/lookups";

export default function AssetsPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole("ADMIN", "SUPER_ADMIN");
  const q = useFetch<Asset[]>("/api/assets");
  const biz = useBusinessOptions();
  const exp = useFetch<Page<{ id: string; expenseNumber: string; description: string; amount: number; assetId?: string }>>(canEdit ? "/api/finance/expenses?size=200&category=ASSET_PURCHASE&status=APPROVED" : null);
  const expOptions = (exp.data?.content ?? []).filter((e) => !e.assetId).map((e) => ({ value: e.id, label: `${e.expenseNumber} · ${e.description} · ${money(e.amount)}` }));
  const bizName = (id: string) => biz.find((b) => b.value === id)?.label ?? "—";

  return (
    <>
      <PageHeader
        title="Assets"
        description="Company equipment with legal ownership, insurance, maintenance and straight-line depreciation. Purchases above the delegated limit need an approved expense."
        actions={canEdit && <FormDialog title="Register asset" trigger="Add asset" fields={assetFields(biz, expOptions)} onSubmit={(v) => api.post("/api/assets", v)} onDone={q.reload} />}
      />
      <Section>
        <Async q={q}>
          {(rows) => (
            <DataTable
              rows={rows}
              columns={[
                { key: "assetCode", header: "Code" },
                { key: "assetName", header: "Asset", render: (a) => <Link className="font-medium hover:underline" href={`/app/assets/${a.id}`}>{a.assetName}</Link> },
                { key: "businessId", header: "Business", render: (a) => bizName(a.businessId) },
                { key: "assetCategory", header: "Category", render: (a) => label(a.assetCategory) },
                { key: "totalQuantity", header: "Qty", align: "right" },
                { key: "bookValue", header: "Book value", align: "right", render: (a) => money(a.bookValue) },
                { key: "insuranceExpiry", header: "Insurance until", render: (a) => date(a.insuranceExpiry) },
                { key: "nextMaintenanceDate", header: "Next service", render: (a) => date(a.nextMaintenanceDate) },
                { key: "status", header: "Status", render: (a) => <StatusBadge value={a.status} /> },
              ]}
            />
          )}
        </Async>
      </Section>
    </>
  );
}
