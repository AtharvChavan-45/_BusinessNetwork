"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import { Async, ActionButton, DataTable, KeyValues, Notice, PageHeader, Section, StatusBadge, runAction, useFetch } from "@/components/kit";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Label } from "@/components/ui/label";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { dateTime, label, money, number, pct } from "@/lib/format";
import type { ApprovalDetail } from "@/lib/types";

type Comment = { id: string; author: string; comment: string; createdAt: string };

function Progress({ approve, reject, required }: { approve: number; reject: number; required: number }) {
  return (
    <div className="space-y-1">
      <div className="relative h-3 overflow-hidden rounded-full bg-muted" role="img" aria-label={`Approved ${approve}%, rejected ${reject}%, required ${required}%`}>
        <div className="absolute inset-y-0 left-0 bg-emerald-600" style={{ width: `${approve}%` }} />
        <div className="absolute inset-y-0 right-0 bg-red-600" style={{ width: `${reject}%` }} />
        <div className="absolute inset-y-0 w-0.5 bg-foreground" style={{ left: `${required}%` }} />
      </div>
      <div className="flex justify-between text-xs text-muted-foreground">
        <span>Approve {pct(approve)}</span>
        <span>Needed {pct(required)}</span>
        <span>Reject {pct(reject)}</span>
      </div>
    </div>
  );
}

function ProposalComments({ proposalId }: { proposalId: string }) {
  const q = useFetch<Comment[]>(`/api/business-proposals/${proposalId}/comments`);
  const [text, setText] = useState("");
  return (
    <Section title="Discussion">
      <Async q={q}>
        {(rows) => (
          <ul className="space-y-3 text-sm">
            {rows.length === 0 && <li className="text-muted-foreground">No comments yet.</li>}
            {rows.map((c) => (
              <li key={c.id} className="rounded-lg border p-3">
                <div className="text-xs text-muted-foreground">{c.author} · {dateTime(c.createdAt)}</div>
                <div className="mt-1 whitespace-pre-wrap">{c.comment}</div>
              </li>
            ))}
          </ul>
        )}
      </Async>
      <div className="mt-4 flex gap-2">
        <Textarea aria-label="Add a comment" value={text} onChange={(e) => setText(e.target.value)} placeholder="Add a comment…" />
        <Button
          disabled={!text.trim()}
          onClick={async () => {
            if (await runAction(() => api.post(`/api/business-proposals/${proposalId}/comments`, { comment: text }), "Comment added")) {
              setText("");
              q.reload();
            }
          }}
        >
          Post
        </Button>
      </div>
    </Section>
  );
}

export default function ApprovalDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { hasRole, user } = useAuth();
  const q = useFetch<ApprovalDetail>(`/api/approvals/${id}`);
  const [comment, setComment] = useState("");

  const vote = async (choice: string) => {
    if (await runAction(() => api.post(`/api/approvals/${id}/votes`, { choice, comment: comment || null }), `Vote recorded: ${label(choice)}`)) {
      setComment("");
      q.reload();
    }
  };

  return (
    <Async q={q} rows={8}>
      {(d) => {
        const a = d.approval;
        return (
          <>
            <PageHeader title={a.title} description={<>{label(a.type)} · requested by {a.requestedByName ?? "—"} · <StatusBadge value={a.status} /></>} />
            <div className="grid gap-6 lg:grid-cols-[1fr_360px]">
              <div className="space-y-6">
                <Section title="Details">
                  <p className="mb-4 text-sm whitespace-pre-wrap">{a.description}</p>
                  <KeyValues
                    items={[
                      ["Amount", money(a.amount)],
                      ["Required approval", pct(a.requiredPercentage)],
                      ["Record date (voting power snapshot)", dateTime(a.recordDate)],
                      ["Deadline", dateTime(a.deadline)],
                      ["Created", dateTime(a.createdAt)],
                      ["Completed", dateTime(a.completedAt)],
                    ]}
                  />
                  {a.statutoryNote && <div className="mt-4"><Notice>{a.statutoryNote}</Notice></div>}
                </Section>
                <Section title="Votes" description="Each shareholder's vote is weighted by voting shares held on the record date. Votes are final once cast.">
                  <Progress approve={Number(a.approvalPercentage)} reject={Number(a.rejectionPercentage)} required={Number(a.requiredPercentage)} />
                  <div className="mt-4">
                    <DataTable
                      searchable={false}
                      rows={d.voters}
                      columns={[
                        { key: "name", header: "Shareholder", render: (v) => `${v.shareholderCode} · ${v.name}` },
                        { key: "votingShares", header: "Voting shares", align: "right", render: (v) => number(v.votingShares) },
                        { key: "votingPower", header: "Power", align: "right", render: (v) => pct(v.votingPower) },
                        { key: "choice", header: "Vote", render: (v) => (v.choice ? <StatusBadge value={v.choice === "APPROVE" ? "APPROVED" : v.choice === "REJECT" ? "REJECTED" : "ABSTAINED"} /> : <span className="text-muted-foreground">Not voted</span>) },
                        { key: "comment", header: "Comment", render: (v) => v.comment ?? "" },
                        { key: "votedAt", header: "When", render: (v) => (v.votedAt ? dateTime(v.votedAt) : "") },
                      ]}
                    />
                  </div>
                </Section>
                {a.type === "BUSINESS_PROPOSAL" && <ProposalComments proposalId={a.referenceId} />}
                <Section title="History">
                  <ul className="space-y-2 text-sm">
                    {d.history.map((h, i) => (
                      <li key={i} className="flex flex-wrap gap-x-2">
                        <span className="text-muted-foreground">{dateTime(h.createdAt)}</span>
                        <span className="font-medium">{label(h.action)}</span>
                        {h.toStatus && <span>→ {label(h.toStatus)}</span>}
                        {h.actor && <span className="text-muted-foreground">by {h.actor}</span>}
                        {h.details && <span className="text-muted-foreground">· {h.details}</span>}
                      </li>
                    ))}
                  </ul>
                </Section>
              </div>
              <div className="space-y-6">
                <Section title="Your vote">
                  {d.myChoice ? (
                    <p className="text-sm">You voted <strong>{label(d.myChoice)}</strong>.</p>
                  ) : d.canVote ? (
                    <div className="space-y-3">
                      <div className="space-y-1.5">
                        <Label htmlFor="vc">Comment (optional)</Label>
                        <Textarea id="vc" value={comment} onChange={(e) => setComment(e.target.value)} />
                      </div>
                      <div className="grid grid-cols-3 gap-2">
                        <Button onClick={() => vote("APPROVE")}>Approve</Button>
                        <Button variant="destructive" onClick={() => vote("REJECT")}>Reject</Button>
                        <Button variant="outline" onClick={() => vote("ABSTAIN")}>Abstain</Button>
                      </div>
                    </div>
                  ) : (
                    <p className="text-sm text-muted-foreground">
                      {hasRole("SHAREHOLDER") ? "You are not an eligible voter for this decision, or voting has closed." : "Only shareholders vote. You can follow progress here."}
                    </p>
                  )}
                </Section>
                {a.status === "PENDING" && (hasRole("SUPER_ADMIN", "ADMIN") || a.requestedByName === user?.fullName) && (
                  <Section title="Withdraw">
                    <p className="mb-3 text-sm text-muted-foreground">Cancelling stops voting. Votes already cast remain on record.</p>
                    <ActionButton variant="destructive" size="sm" prompt="Reason" promptRequired run={(reason) => api.post(`/api/approvals/${id}/cancel`, { reason })} onDone={q.reload} success="Approval cancelled">
                      Cancel approval
                    </ActionButton>
                  </Section>
                )}
              </div>
            </div>
          </>
        );
      }}
    </Async>
  );
}
