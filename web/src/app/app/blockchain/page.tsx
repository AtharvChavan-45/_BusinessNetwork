"use client";

import { useState } from "react";
import { ShieldAlert, ShieldCheck } from "lucide-react";
import { ActionButton, Async, DataTable, ErrorBox, KeyValues, Notice, PageHeader, Section, Stat, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { api, errorMessage } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { dateTime, label } from "@/lib/format";

type Status = { mode: string; enabled: boolean; network: string; channel: string; chaincode: string; message: string; counts: Record<string, number>; records: number; verifiedRecords: number; mismatchedRecords: number; latestEvent?: { sequenceNo: number; chainHash: string } };
type Ev = { id: string; sequence_no: number; event_type: string; aggregate_type: string; aggregate_id: string; payload_hash: string; previous_hash?: string; chain_hash: string; status: string; attempts: number; created_at: string; fabric_tx_id?: string; block_number?: number };
type Local = { intact: boolean; checked: number; issues: { sequenceNo: number; eventType: string; problem: string }[]; checkedAt: string };
type Net = { available: boolean; checked: number; verified: number; mismatched: number; missing: number; message: string; checkedAt: string };

const short = (h?: string) => (h ? `${h.slice(0, 10)}…${h.slice(-6)}` : "—");

export default function BlockchainPage() {
  const { hasRole } = useAuth();
  const [status, setStatus] = useState("");
  const st = useFetch<Status>("/api/blockchain/status");
  const ev = useFetch<Ev[]>(`/api/blockchain/events?size=200${status ? `&status=${status}` : ""}`);
  const [local, setLocal] = useState<Local | null>(null);
  const [net, setNet] = useState<Net | null>(null);
  const [hash, setHash] = useState("");
  const [lookup, setLookup] = useState<unknown[] | null>(null);
  const [lookupErr, setLookupErr] = useState<string | null>(null);
  const [detail, setDetail] = useState<Record<string, unknown> | null>(null);

  return (
    <>
      <PageHeader
        title="Blockchain audit"
        description="Important events (votes, allotments, payments, closings, document hashes) are written to a hash-chained outbox and, when enabled, anchored on Hyperledger Fabric. Only hashes and identifiers go on-chain — never personal data, bank details or documents."
        actions={
          <>
            <ActionButton size="default" run={async () => setLocal((await api.post<Local>("/api/blockchain/verify/local")).data)} success="Local chain checked">Verify local chain</ActionButton>
            {hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN") && <ActionButton size="default" run={async () => setNet((await api.post<Net>("/api/blockchain/verify/network")).data)} success="Network check finished">Verify against network</ActionButton>}
            {hasRole("ADMIN", "SUPER_ADMIN") && <ActionButton size="default" run={() => api.post("/api/blockchain/publish")} onDone={() => { st.reload(); ev.reload(); }} success="Publish cycle ran">Publish now</ActionButton>}
          </>
        }
      />
      <div className="space-y-6">
        <Async q={st}>
          {(s) => (
            <>
              {!s.enabled && <Notice tone="warn"><strong>Blockchain network is disabled.</strong> {s.message} Events stay PENDING locally and are still tamper-evident through the hash chain. Nothing is claimed as confirmed on-chain.</Notice>}
              <div className="grid grid-cols-2 gap-3 lg:grid-cols-6">
                <Stat label="Mode" value={s.mode} hint={`${s.channel} / ${s.chaincode}`} />
                <Stat label="Pending" value={s.counts.PENDING ?? 0} />
                <Stat label="Submitted" value={s.counts.SUBMITTED ?? 0} />
                <Stat label="Confirmed" value={s.counts.CONFIRMED ?? 0} tone={s.counts.CONFIRMED ? "good" : undefined} />
                <Stat label="Failed" value={s.counts.FAILED ?? 0} tone={s.counts.FAILED ? "bad" : undefined} />
                <Stat label="Mismatched" value={s.mismatchedRecords} tone={s.mismatchedRecords ? "bad" : undefined} hint={`${s.verifiedRecords}/${s.records} verified`} />
              </div>
            </>
          )}
        </Async>
        {(local || net) && (
          <div className="grid gap-4 lg:grid-cols-2">
            {local && (
              <Section title="Local hash chain">
                <div className="flex items-center gap-2 text-sm">
                  {local.intact ? <ShieldCheck className="text-emerald-600" /> : <ShieldAlert className="text-red-600" />}
                  {local.intact ? `Intact — ${local.checked} events re-hashed and linked correctly.` : `${local.issues.length} problem(s) found in ${local.checked} events.`}
                </div>
                {local.issues.length > 0 && (
                  <ul className="mt-3 space-y-1 text-sm text-destructive">{local.issues.map((i) => <li key={i.sequenceNo}>#{i.sequenceNo} {i.eventType}: {i.problem}</li>)}</ul>
                )}
                <p className="mt-2 text-xs text-muted-foreground">Checked {dateTime(local.checkedAt)}</p>
              </Section>
            )}
            {net && (
              <Section title="Network verification">
                <KeyValues cols={2} items={[["Network reachable", net.available ? "Yes" : "No"], ["Checked", net.checked], ["Verified", net.verified], ["Mismatched", net.mismatched], ["Missing on chain", net.missing]]} />
                <p className="mt-2 text-sm text-muted-foreground">{net.message}</p>
              </Section>
            )}
          </div>
        )}
        <Section title="Look up a hash" description="Paste a document or payload SHA-256 to find the audit events that reference it.">
          <div className="flex gap-2">
            <Input value={hash} onChange={(e) => setHash(e.target.value)} placeholder="64 hex characters" aria-label="SHA-256" />
            <Button disabled={hash.trim().length < 64} onClick={async () => {
              setLookupErr(null);
              try { setLookup((await api.get<unknown[]>("/api/blockchain/lookup", { params: { sha256: hash.trim() } })).data); } catch (e) { setLookupErr(errorMessage(e)); }
            }}>Look up</Button>
          </div>
          {lookupErr && <div className="mt-3"><ErrorBox message={lookupErr} /></div>}
          {lookup && <pre className="mt-3 max-h-64 overflow-auto rounded-lg bg-muted p-3 text-xs">{lookup.length ? JSON.stringify(lookup, null, 2) : "No events reference this hash."}</pre>}
        </Section>
        <Section title="Audit events" actions={
          <select className={selectClass} value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Status">
            <option value="">All</option>
            {["PENDING", "SUBMITTED", "CONFIRMED", "FAILED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
          </select>
        }>
          <Async q={ev}>
            {(rows) => (
              <DataTable rows={rows}
                onRowClick={async (e) => setDetail((await api.get(`/api/blockchain/events/${e.id}`)).data)}
                columns={[
                  { key: "sequence_no", header: "#", align: "right" },
                  { key: "event_type", header: "Event", render: (e) => label(e.event_type) },
                  { key: "aggregate_type", header: "Record" },
                  { key: "payload_hash", header: "Payload hash", render: (e) => <code className="text-xs">{short(e.payload_hash)}</code> },
                  { key: "chain_hash", header: "Chain hash", render: (e) => <code className="text-xs">{short(e.chain_hash)}</code> },
                  { key: "created_at", header: "Created", render: (e) => dateTime(e.created_at) },
                  { key: "status", header: "Status", render: (e) => <StatusBadge value={e.status} /> },
                ]} />
            )}
          </Async>
        </Section>
      </div>
      <Dialog open={!!detail} onOpenChange={(o) => !o && setDetail(null)}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader><DialogTitle>Audit event</DialogTitle></DialogHeader>
          <pre className="overflow-auto rounded-lg bg-muted p-3 text-xs whitespace-pre-wrap break-all">{JSON.stringify(detail, null, 2)}</pre>
        </DialogContent>
      </Dialog>
    </>
  );
}
