"use client";

import Link from "next/link";
import { Async, DataTable, FormDialog, Notice, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { ShareBars } from "@/components/charts";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { AGREEMENT_STATUSES, EXIT_DECISIONS, INVESTMENT_TYPES, PAYMENT_METHODS } from "@/lib/constants";
import { date, dateTime, label, money, number, pct, todayIST } from "@/lib/format";
import { useDocumentOptions, useShareholderOptions, useUserOptions } from "@/lib/lookups";
import type { Agreement, CapTable, Exit, HoldingHistory, Investment, Shareholder, ShareTxn, Transfer } from "@/lib/types-shareholder";

export default function ShareholdersPage() {
  const { hasRole } = useAuth();
  const admin = hasRole("ADMIN", "SUPER_ADMIN");
  const finance = hasRole("ADMIN", "SUPER_ADMIN", "ACCOUNTANT");
  const cap = useFetch<CapTable>("/api/ownership/cap-table");
  const holders = useFetch<Shareholder[]>("/api/shareholders");
  const inv = useFetch<Investment[]>("/api/investments");
  const txns = useFetch<ShareTxn[]>("/api/share-transactions");
  const transfers = useFetch<Transfer[]>("/api/share-transfers");
  const exits = useFetch<Exit[]>("/api/shareholder-exits");
  const agreements = useFetch<Agreement[]>("/api/shareholder-agreements");
  const history = useFetch<HoldingHistory[]>("/api/ownership/history");
  const shOpts = useShareholderOptions();
  const users = useUserOptions(admin);
  const resolutionDocs = useDocumentOptions(undefined, admin);
  const shareClassId = "00000000-0000-0000-0000-0000000000c1";
  const pendingInvestments = (inv.data ?? []).filter((i) => i.status === "PENDING_ALLOTMENT").map((i) => ({ value: i.id, label: `${i.shareholderName} · ${money(i.amount)}` }));

  return (
    <>
      <PageHeader
        title="Shareholders"
        description="The register of members. Ownership changes only through recorded allotments and transfers, each approved by shareholders and backed by a resolution document."
      />
      <Tabs defaultValue="cap">
        <TabsList className="flex-wrap">
          <TabsTrigger value="cap">Cap table</TabsTrigger>
          <TabsTrigger value="holders">Members</TabsTrigger>
          <TabsTrigger value="investments">Investments</TabsTrigger>
          <TabsTrigger value="allotments">Allotments</TabsTrigger>
          <TabsTrigger value="transfers">Transfers</TabsTrigger>
          <TabsTrigger value="exits">Exits</TabsTrigger>
          <TabsTrigger value="agreements">Agreements</TabsTrigger>
          <TabsTrigger value="history">History</TabsTrigger>
        </TabsList>

        <TabsContent value="cap">
          <Async q={cap}>
            {(c) => (
              <div className="grid gap-4 lg:grid-cols-[1fr_1.4fr]">
                <Section title="Ownership" description={`As of ${date(c.asOf)} · ${number(c.totalShares)} shares · paid-up ${money(c.paidUpCapital)}`}>
                  <ShareBars rows={c.holders.map((h) => ({ label: h.name, value: Number(h.ownershipPercent) }))} />
                </Section>
                <Section title="Holdings">
                  <DataTable searchable={false} rows={c.holders.map((h) => ({ ...h, id: h.shareholderId }))}
                    columns={[
                      { key: "name", header: "Member", render: (h) => `${h.shareholderCode} · ${h.name}` },
                      { key: "totalShares", header: "Shares", align: "right", render: (h) => number(h.totalShares) },
                      { key: "ownershipPercent", header: "Ownership", align: "right", render: (h) => pct(h.ownershipPercent) },
                      { key: "votingPercent", header: "Voting", align: "right", render: (h) => pct(h.votingPercent) },
                      { key: "paidUpValue", header: "Paid-up", align: "right", render: (h) => money(h.paidUpValue) },
                    ]} />
                </Section>
              </div>
            )}
          </Async>
        </TabsContent>

        <TabsContent value="holders">
          <Section title="Members" actions={admin && (
            <FormDialog title="Register shareholder" description="Links an existing user account to a member record. Shares are added later through an allotment or transfer." trigger="Register member" triggerSize="sm"
              fields={[
                { name: "userId", label: "User", type: "select", options: users, required: true, raw: true },
                { name: "shareholderType", label: "Type", type: "select", options: ["INDIVIDUAL", "CORPORATE"], defaultValue: "INDIVIDUAL" },
                { name: "pan", label: "PAN", help: "Encrypted at rest; only a masked value is shown." },
                { name: "address", label: "Address", type: "textarea" },
                { name: "joinedAt", label: "Joined", type: "date", defaultValue: todayIST() },
              ]}
              onSubmit={(v) => api.post("/api/shareholders", v)} onDone={holders.reload} />
          )}>
            <Async q={holders}>
              {(rows) => (
                <DataTable rows={rows}
                  columns={[
                    { key: "shareholderCode", header: "Code" },
                    { key: "name", header: "Name", render: (s) => <span className="font-medium">{s.name}{s.alsoWorker && <span className="ml-1 text-xs text-muted-foreground">(also worker)</span>}</span> },
                    { key: "panMasked", header: "PAN", render: (s) => s.panMasked ?? "—" },
                    { key: "joinedAt", header: "Joined", render: (s) => date(s.joinedAt) },
                    { key: "totalShares", header: "Shares", align: "right", render: (s) => number(s.totalShares) },
                    { key: "ownershipPercent", header: "Ownership", align: "right", render: (s) => pct(s.ownershipPercent) },
                    { key: "totalInvested", header: "Invested", align: "right", render: (s) => money(s.totalInvested) },
                    { key: "status", header: "Status", render: (s) => <StatusBadge value={s.status} /> },
                  ]} />
              )}
            </Async>
          </Section>
        </TabsContent>

        <TabsContent value="investments">
          <Section title="Investments" description="Share application money is held as a liability until shares are allotted." actions={finance && (
            <FormDialog title="Record investment received" trigger="Record investment" triggerSize="sm"
              fields={[
                { name: "shareholderId", label: "Member", type: "select", options: shOpts, required: true, raw: true },
                { name: "investmentType", label: "Type", type: "select", options: INVESTMENT_TYPES, required: true, defaultValue: "SHARE_APPLICATION_MONEY" },
                { name: "amount", label: "Amount (₹)", type: "number", required: true },
                { name: "paymentMethod", label: "Received via", type: "select", options: PAYMENT_METHODS, required: true },
                { name: "paymentReference", label: "Reference / UTR" },
                { name: "investmentDate", label: "Received at", type: "datetime" },
                { name: "notes", label: "Notes", type: "textarea" },
              ]}
              onSubmit={(v) => api.post("/api/investments", v)} onDone={() => { inv.reload(); holders.reload(); }} />
          )}>
            <Async q={inv}>
              {(rows) => (
                <DataTable rows={rows}
                  columns={[
                    { key: "shareholderName", header: "Member", render: (i) => `${i.shareholderCode} · ${i.shareholderName}` },
                    { key: "investmentType", header: "Type", render: (i) => label(i.investmentType) },
                    { key: "amount", header: "Amount", align: "right", render: (i) => money(i.amount) },
                    { key: "paymentMethod", header: "Method", render: (i) => label(i.paymentMethod) },
                    { key: "investmentDate", header: "Date", render: (i) => dateTime(i.investmentDate) },
                    { key: "transactionNumber", header: "Ledger txn", render: (i) => i.transactionNumber ?? "—" },
                    { key: "status", header: "Status", render: (i) => <StatusBadge value={i.status} /> },
                  ]} />
              )}
            </Async>
          </Section>
        </TabsContent>

        <TabsContent value="allotments">
          <Section title="Share transactions" description="Allotment: request → shareholder vote → record with Board resolution and certificate number." actions={admin && (
            <FormDialog title="Request share allotment" trigger="Request allotment" triggerSize="sm"
              fields={[
                { name: "shareholderId", label: "Member", type: "select", options: shOpts, required: true, raw: true },
                { name: "numberOfShares", label: "Number of shares", type: "number", required: true },
                { name: "pricePerShare", label: "Price per share (₹)", type: "number", required: true, defaultValue: 10 },
                { name: "investmentId", label: "Against investment", type: "select", options: pendingInvestments, raw: true },
                { name: "notes", label: "Notes", type: "textarea" },
              ]}
              onSubmit={(v) => api.post("/api/share-allotments", { ...v, shareClassId })} onDone={txns.reload} success="Allotment sent for approval" />
          )}>
            <Async q={txns}>
              {(rows) => (
                <DataTable rows={rows}
                  columns={[
                    { key: "shareholderName", header: "Member", render: (t) => `${t.shareholderCode} · ${t.shareholderName}` },
                    { key: "transactionType", header: "Type", render: (t) => label(t.transactionType) },
                    { key: "numberOfShares", header: "Shares", align: "right", render: (t) => number(t.numberOfShares) },
                    { key: "amount", header: "Amount", align: "right", render: (t) => money(t.amount) },
                    { key: "distinctive", header: "Distinctive nos.", render: (t) => (t.distinctiveFrom ? `${t.distinctiveFrom}–${t.distinctiveTo}` : "—") },
                    { key: "certificateNumber", header: "Certificate", render: (t) => t.certificateNumber ?? "—" },
                    { key: "effectiveDate", header: "Effective", render: (t) => date(t.effectiveDate) },
                    { key: "status", header: "Status", render: (t) => (t.approvalId ? <Link href={`/app/approvals/${t.approvalId}`}><StatusBadge value={t.status} /></Link> : <StatusBadge value={t.status} />) },
                  ]}
                  actions={admin ? (t) => t.status === "APPROVED" && t.transactionType === "ALLOTMENT" ? (
                    <FormDialog title="Record allotment" description="Records the shares in the register. Requires the Board resolution / allotment record document." trigger="Record" triggerSize="xs"
                      fields={[
                        { name: "effectiveDate", label: "Effective date", type: "date", defaultValue: todayIST(), required: true },
                        { name: "resolutionDocumentId", label: "Resolution document", type: "select", options: resolutionDocs, required: true, raw: true },
                        { name: "certificateNumber", label: "Share certificate no.", required: true },
                      ]}
                      onSubmit={(v) => api.post(`/api/share-allotments/${t.id}/record`, v)} onDone={() => { txns.reload(); cap.reload(); holders.reload(); }} success="Allotment recorded" />
                  ) : null : undefined} />
              )}
            </Async>
          </Section>
        </TabsContent>

        <TabsContent value="transfers">
          <Section title="Share transfers" description="Transfers need shareholder approval and an executed instrument of transfer (SH-4) with stamp duty paid." actions={hasRole("ADMIN", "SUPER_ADMIN", "SHAREHOLDER") && (
            <FormDialog title="Request share transfer" trigger="Request transfer" triggerSize="sm"
              fields={[
                { name: "fromShareholderId", label: "From", type: "select", options: shOpts, required: true, raw: true },
                { name: "toShareholderId", label: "To", type: "select", options: shOpts, required: true, raw: true },
                { name: "numberOfShares", label: "Shares", type: "number", required: true },
                { name: "considerationAmount", label: "Consideration (₹)", type: "number" },
                { name: "notes", label: "Notes", type: "textarea" },
              ]}
              onSubmit={(v) => api.post("/api/share-transfers", { ...v, shareClassId })} onDone={transfers.reload} success="Transfer sent for approval" />
          )}>
            <Async q={transfers}>
              {(rows) => (
                <DataTable rows={rows} empty="No transfers."
                  columns={[
                    { key: "fromName", header: "From" },
                    { key: "toName", header: "To" },
                    { key: "numberOfShares", header: "Shares", align: "right", render: (t) => number(t.numberOfShares) },
                    { key: "considerationAmount", header: "Consideration", align: "right", render: (t) => money(t.considerationAmount) },
                    { key: "transferDate", header: "Date", render: (t) => date(t.transferDate) },
                    { key: "status", header: "Status", render: (t) => <StatusBadge value={t.status} /> },
                  ]}
                  actions={admin ? (t) => t.status === "APPROVED" ? (
                    <FormDialog title="Record transfer" trigger="Record" triggerSize="xs"
                      fields={[
                        { name: "transferDate", label: "Transfer date", type: "date", defaultValue: todayIST(), required: true },
                        { name: "instrumentDocumentId", label: "Instrument of transfer (SH-4)", type: "select", options: resolutionDocs, required: true, raw: true },
                        { name: "resolutionDocumentId", label: "Board resolution", type: "select", options: resolutionDocs, raw: true },
                        { name: "stampDutyPaid", label: "Stamp duty paid", type: "checkbox" },
                      ]}
                      onSubmit={(v) => api.post(`/api/share-transfers/${t.id}/record`, v)} onDone={() => { transfers.reload(); cap.reload(); }} success="Transfer recorded" />
                  ) : null : undefined} />
              )}
            </Async>
          </Section>
        </TabsContent>

        <TabsContent value="exits">
          <Section title="Exit requests" actions={hasRole("SHAREHOLDER") && (
            <FormDialog title="Request to exit" description="Starts a review. Your shares stay yours until a transfer or buy-back is approved and recorded." trigger="Request exit" triggerSize="sm" triggerVariant="outline"
              fields={[
                { name: "proposedExitRoute", label: "Proposed route", type: "select", options: ["TRANSFER_TO_EXISTING", "TRANSFER_TO_NEW", "BUYBACK", "OTHER"], required: true },
                { name: "reason", label: "Reason", type: "textarea", required: true },
              ]}
              onSubmit={(v) => api.post("/api/shareholder-exits", v)} onDone={exits.reload} />
          )}>
            <Async q={exits}>
              {(rows) => (
                <DataTable rows={rows} empty="No exit requests."
                  columns={[
                    { key: "shareholderName", header: "Member" },
                    { key: "proposedExitRoute", header: "Route", render: (e) => label(e.proposedExitRoute) },
                    { key: "reason", header: "Reason" },
                    { key: "createdAt", header: "Requested", render: (e) => dateTime(e.createdAt) },
                    { key: "status", header: "Status", render: (e) => <StatusBadge value={e.status} /> },
                  ]}
                  actions={admin ? (e) => ["REQUESTED", "UNDER_REVIEW"].includes(e.status) ? (
                    <FormDialog title="Decide exit request" trigger="Decide" triggerSize="xs"
                      fields={[{ name: "status", label: "Decision", type: "select", options: EXIT_DECISIONS, required: true }, { name: "resolutionNotes", label: "Notes", type: "textarea" }]}
                      onSubmit={(v) => api.put(`/api/shareholder-exits/${e.id}`, v)} onDone={exits.reload} />
                  ) : null : undefined} />
              )}
            </Async>
          </Section>
        </TabsContent>

        <TabsContent value="agreements">
          <Section title="Shareholder agreements" actions={admin && (
            <FormDialog title="Add agreement version" trigger="Add agreement" triggerSize="sm"
              fields={[
                { name: "agreementName", label: "Name", required: true },
                { name: "documentId", label: "Signed document", type: "select", options: resolutionDocs, required: true, raw: true },
                { name: "effectiveDate", label: "Effective", type: "date" },
                { name: "expiryDate", label: "Expires", type: "date" },
                { name: "approvalStatus", label: "Status", type: "select", options: AGREEMENT_STATUSES, defaultValue: "DRAFT" },
              ]}
              onSubmit={(v) => api.post("/api/shareholder-agreements", v)} onDone={agreements.reload} />
          )}>
            <Async q={agreements}>
              {(rows) => (
                <DataTable rows={rows} empty="No agreements recorded."
                  columns={[
                    { key: "agreementName", header: "Agreement" },
                    { key: "versionNumber", header: "Version", render: (a) => `v${a.versionNumber}` },
                    { key: "effectiveDate", header: "Effective", render: (a) => date(a.effectiveDate) },
                    { key: "expiryDate", header: "Expires", render: (a) => date(a.expiryDate) },
                    { key: "approvalStatus", header: "Status", render: (a) => <StatusBadge value={a.approvalStatus} /> },
                  ]} />
              )}
            </Async>
          </Section>
        </TabsContent>

        <TabsContent value="history">
          <Section title="Holding history" description="Effective-dated holdings. Voting power on any record date is taken from this history.">
            <Async q={history}>
              {(rows) => (
                <DataTable rows={rows.map((h, i) => ({ ...h, id: String(i) }))}
                  columns={[
                    { key: "shareholderName", header: "Member", render: (h) => `${h.shareholderCode} · ${h.shareholderName}` },
                    { key: "numberOfShares", header: "Shares", align: "right", render: (h) => number(h.numberOfShares) },
                    { key: "effectiveFrom", header: "From", render: (h) => date(h.effectiveFrom) },
                    { key: "effectiveTo", header: "To", render: (h) => (h.effectiveTo ? date(h.effectiveTo) : "Current") },
                    { key: "status", header: "Status", render: (h) => <StatusBadge value={h.status} /> },
                  ]} />
              )}
            </Async>
          </Section>
        </TabsContent>
      </Tabs>
      {!admin && <div className="mt-4"><Notice>Read-only register. Changes are made by administrators after shareholder approval.</Notice></div>}
    </>
  );
}
