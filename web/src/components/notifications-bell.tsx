"use client";

import { useCallback, useEffect, useState } from "react";
import { Bell } from "lucide-react";
import { toast } from "sonner";
import { useRouter } from "next/navigation";
import { API_URL, api, tokens } from "@/lib/api";
import { dateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";

type Note = { id: string; title: string; message: string; type: string; link?: string; read: boolean; createdAt: string };

export function NotificationsBell() {
  const router = useRouter();
  const [count, setCount] = useState(0);
  const [items, setItems] = useState<Note[]>([]);

  const load = useCallback(async () => {
    try {
      const [c, list] = await Promise.all([
        api.get<{ count?: number; unread?: number }>("/api/notifications/unread-count"),
        api.get<{ content: Note[] }>("/api/notifications?size=8"),
      ]);
      setCount(Number(c.data.count ?? c.data.unread ?? Object.values(c.data)[0] ?? 0));
      setItems(list.data.content);
    } catch {
      /* the bell is non-critical */
    }
  }, []);

  useEffect(() => {
    // Initial fetch; state updates happen after the awaited requests, not synchronously.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    load();
    // Server-sent events: the API accepts the access token as a query parameter for EventSource.
    let es: EventSource | null = null;
    let retry: ReturnType<typeof setTimeout> | undefined;
    const connect = () => {
      const t = tokens.access;
      if (!t) return;
      es = new EventSource(`${API_URL}/api/notifications/stream?access_token=${encodeURIComponent(t)}`);
      es.addEventListener("notification", (ev) => {
        try {
          const n = JSON.parse((ev as MessageEvent).data) as Note;
          toast(n.title, { description: n.message });
        } catch {
          /* ignore malformed */
        }
        load();
      });
      es.onerror = () => {
        es?.close();
        retry = setTimeout(connect, 15000); // token may have rotated; reconnect with the fresh one
      };
    };
    connect();
    return () => {
      es?.close();
      if (retry) clearTimeout(retry);
    };
  }, [load]);

  const open = async (n: Note) => {
    if (!n.read) await api.post(`/api/notifications/${n.id}/read`).catch(() => {});
    load();
    router.push("/app/notifications");
  };

  return (
    <DropdownMenu>
      <DropdownMenuTrigger render={<Button variant="ghost" size="icon" aria-label={`Notifications, ${count} unread`} className="relative" />}>
        <Bell />
        {count > 0 && (
          <span className="absolute -top-0.5 -right-0.5 min-w-4 rounded-full bg-red-600 px-1 text-[10px] leading-4 font-semibold text-white">
            {count > 99 ? "99+" : count}
          </span>
        )}
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-80">
        <div className="px-1.5 py-1 text-xs font-medium text-muted-foreground">Notifications</div>
        <DropdownMenuSeparator />
        {items.length === 0 && <div className="px-2 py-4 text-center text-sm text-muted-foreground">No notifications</div>}
        {items.map((n) => (
          <DropdownMenuItem key={n.id} onClick={() => open(n)} className="flex flex-col items-start gap-0.5">
            <span className={n.read ? "text-muted-foreground" : "font-medium"}>{n.title}</span>
            <span className="line-clamp-2 text-xs text-muted-foreground">{n.message}</span>
            <span className="text-[10px] text-muted-foreground">{dateTime(n.createdAt)}</span>
          </DropdownMenuItem>
        ))}
        <DropdownMenuSeparator />
        <DropdownMenuItem onClick={() => router.push("/app/notifications")}>View all</DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
