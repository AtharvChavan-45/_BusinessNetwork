"use client";

import { useState } from "react";
import { Download } from "lucide-react";
import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { api, download, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { ACCESS_LEVELS, DOCUMENT_TYPES } from "@/lib/constants";
import { date, dateTime, label } from "@/lib/format";

type Doc = {
  id: string; groupId: string; version: number; latest: boolean; documentType: string; documentName: string; contentType: string; sizeBytes: number; sha256: string;
  referenceType?: string; referenceId?: string; accessLevel: string; issueDate?: string; expiryDate?: string; verificationStatus: string; signatureStatus: string; uploadedAt: string;
};

const kb = (n: number) => (n > 1024 * 1024 ? `${(n / 1024 / 1024).toFixed(1)} MB` : `${Math.ceil(n / 1024)} KB`);

function upload(v: Record<string, unknown>) {
  const fd = new FormData();
  fd.append("file", v.file as File);
  for (const k of ["documentType", "documentName", "accessLevel", "issueDate", "expiryDate", "replacesGroupId"]) if (v[k]) fd.append(k, String(v[k]));
  return api.post("/api/documents", fd);
}

export default function DocumentsPage() {
  const { hasRole } = useAuth();
  const isAdmin = hasRole("ADMIN", "SUPER_ADMIN");
  const [type, setType] = useState("");
  const q = useFetch<Page<Doc>>(`/api/documents?size=200${type ? `&type=${type}` : ""}`);
  const [versionsOf, setVersionsOf] = useState<Doc | null>(null);
  const versions = useFetch<Doc[]>(versionsOf ? `/api/documents/groups/${versionsOf.groupId}/versions` : null);

  const fileFields = (replaces?: Doc) => [
    { name: "file", label: "File (PDF, image, CSV, DOCX, XLSX · max 20 MB)", type: "file" as const, required: true },
    { name: "documentType", label: "Type", type: "select" as const, options: DOCUMENT_TYPES, required: true, defaultValue: replaces?.documentType },
    { name: "documentName", label: "Name", defaultValue: replaces?.documentName },
    { name: "accessLevel", label: "Who can see it", type: "select" as const, options: ACCESS_LEVELS, defaultValue: replaces?.accessLevel ?? "ALL_INTERNAL" },
    { name: "issueDate", label: "Issue date", type: "date" as const },
    { name: "expiryDate", label: "Expiry date", type: "date" as const, help: "You will be reminded before it expires." },
    ...(replaces ? [{ name: "replacesGroupId", label: "Replaces", defaultValue: replaces.groupId, raw: true }] : []),
  ];

  return (
    <>
      <PageHeader
        title="Documents"
        description="Legal and operational files with versioning. Each file's SHA-256 is recorded in the audit chain; the files themselves never go on a blockchain."
        actions={<FormDialog title="Upload document" trigger="Upload" fields={fileFields()} onSubmit={upload} onDone={q.reload} success="Uploaded" />}
      />
      <Section actions={
        <select className={`${selectClass} w-64`} value={type} onChange={(e) => setType(e.target.value)} aria-label="Type">
          <option value="">All types</option>
          {DOCUMENT_TYPES.map((t) => <option key={t} value={t}>{label(t)}</option>)}
        </select>
      }>
        <Async q={q}>
          {(p) => (
            <DataTable
              rows={p.content}
              columns={[
                { key: "documentName", header: "Name", render: (d) => <span className="font-medium">{d.documentName}</span> },
                { key: "documentType", header: "Type", render: (d) => label(d.documentType) },
                { key: "version", header: "Ver.", render: (d) => `v${d.version}` },
                { key: "accessLevel", header: "Access", render: (d) => label(d.accessLevel) },
                { key: "sizeBytes", header: "Size", align: "right", render: (d) => kb(d.sizeBytes) },
                { key: "expiryDate", header: "Expires", render: (d) => date(d.expiryDate) },
                { key: "verificationStatus", header: "Verified", render: (d) => <StatusBadge value={d.verificationStatus} /> },
                { key: "signatureStatus", header: "Signature", render: (d) => <StatusBadge value={d.signatureStatus} /> },
                { key: "sha256", header: "SHA-256", render: (d) => <code className="text-xs" title={d.sha256}>{d.sha256.slice(0, 12)}…</code> },
              ]}
              actions={(d) => (
                <>
                  <ActionButton run={() => download(`/api/documents/${d.id}/download`, d.documentName)} success="Downloaded"><Download /></ActionButton>
                  {d.version > 1 && <ActionButton run={async () => setVersionsOf(d)}>History</ActionButton>}
                  <FormDialog title={`New version of ${d.documentName}`} trigger="New version" triggerVariant="ghost" triggerSize="xs" fields={fileFields(d)} onSubmit={upload} onDone={q.reload} success="New version uploaded" />
                  {isAdmin && d.verificationStatus === "UNVERIFIED" && (
                    <>
                      <ActionButton prompt="Verification notes" run={(notes) => api.post(`/api/documents/${d.id}/verify`, { verified: true, notes })} onDone={q.reload} success="Marked verified">Verify</ActionButton>
                      <ActionButton variant="destructive" prompt="Why is it rejected?" promptRequired run={(notes) => api.post(`/api/documents/${d.id}/verify`, { verified: false, notes })} onDone={q.reload}>Reject</ActionButton>
                    </>
                  )}
                  {isAdmin && d.signatureStatus === "NOT_SIGNED" && (
                    <ActionButton prompt="Signature reference (e.g. DSC/e-sign transaction ID)" promptRequired run={(signatureReference) => api.post(`/api/documents/${d.id}/signature`, { signatureReference })} onDone={q.reload} success="Signature recorded">Record signature</ActionButton>
                  )}
                </>
              )}
            />
          )}
        </Async>
      </Section>
      <Dialog open={!!versionsOf} onOpenChange={(o) => !o && setVersionsOf(null)}>
        <DialogContent className="sm:max-w-2xl">
          <DialogHeader><DialogTitle>Version history · {versionsOf?.documentName}</DialogTitle></DialogHeader>
          <Async q={versions}>
            {(rows) => (
              <DataTable searchable={false} rows={rows}
                columns={[
                  { key: "version", header: "Version", render: (d) => `v${d.version}${d.latest ? " (latest)" : ""}` },
                  { key: "uploadedAt", header: "Uploaded", render: (d) => dateTime(d.uploadedAt) },
                  { key: "sha256", header: "SHA-256", render: (d) => <code className="text-xs">{d.sha256.slice(0, 16)}…</code> },
                ]}
                actions={(d) => <ActionButton run={() => download(`/api/documents/${d.id}/download`, d.documentName)}><Download /></ActionButton>} />
            )}
          </Async>
        </DialogContent>
      </Dialog>
    </>
  );
}
