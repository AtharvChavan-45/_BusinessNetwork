"use client";

import { Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { date, label, money, todayIST } from "@/lib/format";

type Account = { id: string; accountName: string; accountType: string; ledgerCode: string; last4?: string; balance: number; status: string };
type Recon = { id: string; accountId: string; transactionId?: string; bankReference?: string; gatewayReference?: string; statementDate: string; expectedAmount?: number; actualAmount: number; reconciliationStatus: string; remarks?: string; reconciliationDate?: string };

export default function ReconciliationPage() {
  const { hasRole } = useAuth();
  const accounts = useFetch<Account[]>("/api/finance/accounts");
  const recs = useFetch<Recon[]>("/api/finance/reconciliations");
  const accName = (id: string) => accounts.data?.find((a) => a.id === id)?.accountName ?? "—";
  return (
    <>
      <PageHeader
        title="Reconciliation"
        description="Match the ledger against bank statements and gateway settlements. Differences are flagged, never silently adjusted."
        actions={
          hasRole("ACCOUNTANT", "SUPER_ADMIN") && (
            <FormDialog title="Reconcile a statement line" trigger="Reconcile"
              fields={[
                { name: "accountId", label: "Money account", type: "select", options: (accounts.data ?? []).map((a) => ({ value: a.id, label: a.accountName })), required: true, raw: true },
                { name: "transactionNumber", label: "Ledger transaction no.", placeholder: "TXN-2026-000001" },
                { name: "bankReference", label: "Bank reference / UTR" },
                { name: "gatewayReference", label: "Gateway reference" },
                { name: "statementDate", label: "Statement date", type: "date", defaultValue: todayIST(), required: true },
                { name: "actualAmount", label: "Amount on statement (₹)", type: "number", required: true },
                { name: "remarks", label: "Remarks", type: "textarea" },
              ]}
              onSubmit={(v) => api.post("/api/finance/reconciliations", v)} onDone={recs.reload} success="Reconciliation recorded" />
          )
        }
      />
      <div className="space-y-6">
        <Section title="Money accounts" description="Ledger balances. Only the last 4 digits of bank accounts are ever shown.">
          <Async q={accounts}>
            {(rows) => (
              <DataTable searchable={false} rows={rows}
                columns={[
                  { key: "accountName", header: "Account", render: (a) => `${a.accountName}${a.last4 ? ` ••${a.last4}` : ""}` },
                  { key: "accountType", header: "Type", render: (a) => label(a.accountType) },
                  { key: "ledgerCode", header: "Ledger code" },
                  { key: "balance", header: "Ledger balance", align: "right", render: (a) => <span className={a.balance < 0 ? "text-red-600" : ""}>{money(a.balance)}</span> },
                  { key: "status", header: "Status", render: (a) => <StatusBadge value={a.status} /> },
                ]} />
            )}
          </Async>
        </Section>
        <Section title="Reconciliations">
          <Async q={recs}>
            {(rows) => (
              <DataTable rows={rows} empty="Nothing reconciled yet."
                columns={[
                  { key: "statementDate", header: "Statement date", render: (r) => date(r.statementDate) },
                  { key: "accountId", header: "Account", render: (r) => accName(r.accountId) },
                  { key: "remarks", header: "Remarks", render: (r) => r.remarks ?? "" },
                  { key: "bankReference", header: "Reference", render: (r) => r.bankReference ?? r.gatewayReference ?? "—" },
                  { key: "expectedAmount", header: "Ledger", align: "right", render: (r) => money(r.expectedAmount) },
                  { key: "actualAmount", header: "Statement", align: "right", render: (r) => money(r.actualAmount) },
                  { key: "difference", header: "Difference", align: "right", render: (r) => money(Number(r.actualAmount) - Number(r.expectedAmount ?? 0)) },
                  { key: "reconciliationStatus", header: "Status", render: (r) => <StatusBadge value={r.reconciliationStatus} /> },
                ]} />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
