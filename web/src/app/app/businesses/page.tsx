"use client";

import Link from "next/link";
import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { CoverPhoto, PhotoEditor } from "@/components/photos";
import { useAuth } from "@/lib/auth";
import { BUSINESS_STATUSES } from "@/lib/constants";
import { date, dateTime, money, todayIST } from "@/lib/format";
import type { Business } from "@/lib/types";

type Proposal = {
  id: string; businessName: string; businessCategory: string; description: string; estimatedInvestment: number; expectedRevenue: number;
  expectedExpenses: number; expectedMonthlyProfit: number; status: string; approvalId?: string; proposedByName: string; createdAt: string;
};
type Category = { id: string; name: string; description?: string };

export default function BusinessesPage() {
  const { hasRole } = useAuth();
  const isAdmin = hasRole("ADMIN", "SUPER_ADMIN");
  const biz = useFetch<Business[]>("/api/businesses");
  const props = useFetch<Proposal[]>("/api/business-proposals");
  const cats = useFetch<Category[]>("/api/business-categories");
  const catOptions = (cats.data ?? []).map((c) => c.name);

  return (
    <>
      <PageHeader
        title="Businesses"
        description="A new business line starts as a shareholder proposal. Once shareholders approve it by the required weighted vote, an admin establishes it."
        actions={
          <>
            {hasRole("SHAREHOLDER") && (
              <FormDialog
                title="Propose a new business"
                description="Opens a shareholder vote. Figures are monthly estimates."
                trigger="Propose business"
                fields={[
                  { name: "businessName", label: "Business name", required: true },
                  { name: "businessCategory", label: "Category", type: "select", options: catOptions, required: true },
                  { name: "description", label: "Description and plan", type: "textarea", required: true },
                  { name: "estimatedInvestment", label: "Estimated investment (₹)", type: "number", required: true },
                  { name: "expectedRevenue", label: "Expected monthly revenue (₹)", type: "number", required: true },
                  { name: "expectedExpenses", label: "Expected monthly expenses (₹)", type: "number", required: true },
                ]}
                submitLabel="Submit for vote"
                success="Proposal submitted for voting"
                onSubmit={(v) => api.post("/api/business-proposals", v)}
                onDone={props.reload}
              />
            )}
            {isAdmin && (
              <FormDialog
                title="Add business category"
                trigger="Add category"
                triggerVariant="outline"
                fields={[
                  { name: "name", label: "Name", required: true },
                  { name: "description", label: "Description", type: "textarea" },
                ]}
                onSubmit={(v) => api.post("/api/business-categories", v)}
                onDone={cats.reload}
              />
            )}
          </>
        }
      />
      <div className="space-y-6">
        <Section title="Operating businesses">
          <Async q={biz}>
            {(rows) => (
              <DataTable
                rows={rows}
                columns={[
                  { key: "businessName", header: "Business", render: (b) => (
                    <span className="flex items-center gap-3 font-medium">
                      <CoverPhoto photo={b.images?.[0]} className="size-10 shrink-0 rounded-xl" />
                      {b.businessName}
                    </span>
                  ) },
                  { key: "businessCategory", header: "Category" },
                  { key: "startDate", header: "Started", render: (b) => date(b.startDate) },
                  { key: "initialBudget", header: "Initial budget", align: "right", render: (b) => money(b.initialBudget) },
                  { key: "status", header: "Status", render: (b) => <StatusBadge value={b.status} /> },
                ]}
                actions={
                  isAdmin
                    ? (b) => (
                        <>
                        <PhotoEditor name={b.businessName} photos={b.images} endpoint={`/api/businesses/${b.id}/images`} onDone={biz.reload} />
                        <FormDialog
                          title={`Edit ${b.businessName}`}
                          trigger="Edit"
                          triggerVariant="outline"
                          triggerSize="xs"
                          fields={[
                            { name: "description", label: "Description", type: "textarea", defaultValue: b.description },
                            { name: "status", label: "Status", type: "select", options: BUSINESS_STATUSES, defaultValue: b.status, required: true },
                          ]}
                          onSubmit={(v) => api.put(`/api/businesses/${b.id}`, v)}
                          onDone={biz.reload}
                        />
                        </>
                      )
                    : undefined
                }
              />
            )}
          </Async>
        </Section>
        <Section title="Proposals">
          <Async q={props}>
            {(rows) => (
              <DataTable
                rows={rows}
                columns={[
                  { key: "businessName", header: "Proposal", render: (p) => (p.approvalId ? <Link className="font-medium hover:underline" href={`/app/approvals/${p.approvalId}`}>{p.businessName}</Link> : p.businessName) },
                  { key: "proposedByName", header: "Proposed by" },
                  { key: "estimatedInvestment", header: "Investment", align: "right", render: (p) => money(p.estimatedInvestment) },
                  { key: "expectedMonthlyProfit", header: "Exp. monthly profit", align: "right", render: (p) => money(p.expectedMonthlyProfit) },
                  { key: "createdAt", header: "Created", render: (p) => dateTime(p.createdAt) },
                  { key: "status", header: "Status", render: (p) => <StatusBadge value={p.status} /> },
                ]}
                actions={(p) => (
                  <>
                    {isAdmin && p.status === "APPROVED" && (
                      <FormDialog
                        title={`Establish ${p.businessName}`}
                        description="Creates the operating business. Shareholders approved it; this records the start."
                        trigger="Establish"
                        triggerSize="xs"
                        fields={[
                          { name: "startDate", label: "Start date", type: "date", defaultValue: todayIST(), required: true },
                          { name: "description", label: "Description", type: "textarea", defaultValue: p.description },
                        ]}
                        onSubmit={(v) => api.post(`/api/business-proposals/${p.id}/establish`, v)}
                        onDone={() => {
                          props.reload();
                          biz.reload();
                        }}
                      />
                    )}
                    {["DRAFT", "VOTING"].includes(p.status) && hasRole("SHAREHOLDER") && (
                      <ActionButton confirm="Withdraw this proposal? Voting will stop." variant="destructive" run={() => api.post(`/api/business-proposals/${p.id}/withdraw`)} onDone={props.reload}>
                        Withdraw
                      </ActionButton>
                    )}
                  </>
                )}
              />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
