"use client";

import { ActionButton, Async, DataTable, PageHeader, Section, useFetch } from "@/components/kit";
import { api, type Page } from "@/lib/api";
import { dateTime, label } from "@/lib/format";

type N = { id: string; title: string; message: string; type: string; link?: string; read: boolean; createdAt: string };

export default function NotificationsPage() {
  const q = useFetch<Page<N>>("/api/notifications?size=200");
  return (
    <>
      <PageHeader title="Notifications" description="Live updates arrive instantly while you are signed in. Email/SMS delivery depends on the server's mail settings."
        actions={<ActionButton size="default" run={() => api.post("/api/notifications/read-all")} onDone={q.reload} success="All marked as read">Mark all read</ActionButton>} />
      <Section>
        <Async q={q}>
          {(p) => (
            <DataTable rows={p.content} empty="No notifications."
              columns={[
                { key: "title", header: "Notification", render: (n) => <div className={n.read ? "text-muted-foreground" : ""}><div className={n.read ? "" : "font-medium"}>{n.title}</div><div className="text-xs">{n.message}</div></div> },
                { key: "type", header: "Type", render: (n) => label(n.type) },
                { key: "createdAt", header: "When", render: (n) => dateTime(n.createdAt) },
              ]}
              actions={(n) => (!n.read ? <ActionButton run={() => api.post(`/api/notifications/${n.id}/read`)} onDone={q.reload} success="Marked read">Mark read</ActionButton> : null)} />
          )}
        </Async>
      </Section>
    </>
  );
}
