"use client";

import { useState } from "react";
import { Async, DataTable, ErrorBox, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { JournalLines, type Journal } from "@/components/journal-lines";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Label } from "@/components/ui/label";
import { Input } from "@/components/ui/input";
import { api, errorMessage, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { date, dateTime, money } from "@/lib/format";
import { toast } from "sonner";

type Line = { accountCode: string; debit: string; credit: string; description: string };

function CorrectionDialog({ j, onClose }: { j: Journal | null; onClose: () => void }) {
  const [reason, setReason] = useState("");
  const [lines, setLines] = useState<Line[]>([]);
  const [err, setErr] = useState<string | null>(null);
  const reset = () => {
    setReason("");
    setErr(null);
    setLines(j ? j.lines.map((l) => ({ accountCode: l.accountCode, debit: String(l.debit || ""), credit: String(l.credit || ""), description: l.description ?? "" })) : []);
  };
  const dr = lines.reduce((s, l) => s + (Number(l.debit) || 0), 0);
  const cr = lines.reduce((s, l) => s + (Number(l.credit) || 0), 0);
  const submit = async () => {
    try {
      await api.post("/api/finance/corrections", {
        journalEntryId: j!.id, reason,
        replacementLines: lines.filter((l) => l.accountCode).map((l) => ({ accountCode: l.accountCode, debit: Number(l.debit) || 0, credit: Number(l.credit) || 0, description: l.description || null })),
      });
      toast.success("Correction requested; it goes to shareholder approval");
      onClose();
    } catch (e) {
      setErr(errorMessage(e));
    }
  };
  return (
    <Dialog open={!!j} onOpenChange={(o) => (o ? reset() : onClose())}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle>Request correction · {j?.entryNumber}</DialogTitle>
          <DialogDescription>The original entry is never edited. If approved, it is reversed and these replacement lines are posted. Leave lines empty to only reverse.</DialogDescription>
        </DialogHeader>
        <div className="space-y-3">
          <div className="space-y-1.5"><Label htmlFor="cr">Reason</Label><Textarea id="cr" value={reason} onChange={(e) => setReason(e.target.value)} /></div>
          {lines.map((l, i) => (
            <div key={i} className="grid grid-cols-[1fr_1fr_1fr_2fr_auto] gap-2">
              {(["accountCode", "debit", "credit", "description"] as const).map((k) => (
                <Input key={k} aria-label={k} placeholder={k} value={l[k]} onChange={(e) => setLines((s) => s.map((x, xi) => (xi === i ? { ...x, [k]: e.target.value } : x)))} />
              ))}
              <Button variant="ghost" size="sm" onClick={() => setLines((s) => s.filter((_, xi) => xi !== i))}>Remove</Button>
            </div>
          ))}
          <div className="flex items-center justify-between text-sm">
            <Button variant="outline" size="sm" onClick={() => setLines((s) => [...s, { accountCode: "", debit: "", credit: "", description: "" }])}>Add line</Button>
            <span className={Math.abs(dr - cr) > 0.001 ? "text-destructive" : "text-muted-foreground"}>Dr {money(dr)} · Cr {money(cr)}</span>
          </div>
          {err && <ErrorBox message={err} />}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>Cancel</Button>
          <Button disabled={!reason.trim() || Math.abs(dr - cr) > 0.001} onClick={submit}>Submit for approval</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

export default function JournalsPage() {
  const { hasRole } = useAuth();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [open, setOpen] = useState<Journal | null>(null);
  const [correct, setCorrect] = useState<Journal | null>(null);
  const q = useFetch<Page<Journal>>(`/api/finance/journal-entries?size=200${from ? `&from=${from}` : ""}${to ? `&to=${to}` : ""}`);
  const corr = useFetch<{ id: string; journalEntryId: string; reason: string; status: string; createdAt: string }[]>("/api/finance/corrections");
  return (
    <>
      <PageHeader title="Journal entries" description="The general journal. Entries are append-only: the database rejects updates and deletes, and every entry must balance." />
      <div className="space-y-6">
        <Section actions={<><Input type="date" className="w-40" value={from} onChange={(e) => setFrom(e.target.value)} aria-label="From" /><Input type="date" className="w-40" value={to} onChange={(e) => setTo(e.target.value)} aria-label="To" /></>}>
          <Async q={q}>
            {(p) => (
              <DataTable
                rows={p.content}
                onRowClick={setOpen}
                columns={[
                  { key: "entryNumber", header: "Entry", render: (j) => <span className="font-medium">{j.entryNumber}</span> },
                  { key: "entryDate", header: "Date", render: (j) => date(j.entryDate) },
                  { key: "description", header: "Description", className: "max-w-80 truncate" },
                  { key: "sourceType", header: "Source", render: (j) => j.sourceType ?? "Manual" },
                  { key: "totalDebit", header: "Amount", align: "right", render: (j) => money(j.totalDebit) },
                  { key: "reversed", header: "", render: (j) => (j.reversed ? <StatusBadge value="REVERSED" /> : null) },
                ]}
                actions={hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN") ? (j) => (!j.reversed ? <Button size="xs" variant="outline" onClick={() => setCorrect(j)}>Correct</Button> : null) : undefined}
              />
            )}
          </Async>
        </Section>
        <Section title="Correction requests">
          <Async q={corr}>
            {(rows) => (
              <DataTable searchable={false} rows={rows} empty="No corrections requested."
                columns={[
                  { key: "createdAt", header: "Requested", render: (c) => dateTime(c.createdAt) },
                  { key: "reason", header: "Reason" },
                  { key: "status", header: "Status", render: (c) => <StatusBadge value={c.status} /> },
                ]} />
            )}
          </Async>
        </Section>
      </div>
      <Dialog open={!!open} onOpenChange={(o) => !o && setOpen(null)}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
          {open && (
            <>
              <DialogHeader>
                <DialogTitle>{open.entryNumber}</DialogTitle>
                <DialogDescription>{date(open.entryDate)} · {open.description} · by {open.createdBy}</DialogDescription>
              </DialogHeader>
              <JournalLines lines={open.lines} />
            </>
          )}
        </DialogContent>
      </Dialog>
      <CorrectionDialog j={correct} onClose={() => { setCorrect(null); corr.reload(); }} />
    </>
  );
}
