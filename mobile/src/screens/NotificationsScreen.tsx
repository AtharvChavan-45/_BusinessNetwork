import { Button, Card, Empty, ErrorText, Loading, P, Screen } from "../components/ui";
import { api, type Page } from "../lib/api";
import { dateTime } from "../lib/format";
import type { Notification } from "../lib/types";
import { useApi } from "../lib/useApi";

export default function NotificationsScreen() {
  const q = useApi<Page<Notification>>("/api/notifications?size=100");
  const read = (id?: string) => api.post(id ? `/api/notifications/${id}/read` : "/api/notifications/read-all").then(q.reload, () => undefined);
  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <Button title="Mark all read" variant="outline" onPress={() => read()} />
      <ErrorText>{q.error}</ErrorText>
      {!q.data && q.loading && <Loading />}
      {q.data?.content.length === 0 && <Empty>No notifications.</Empty>}
      {q.data?.content.map((n) => (
        <Card key={n.id} onPress={n.read ? undefined : () => read(n.id)} style={n.read ? { opacity: 0.6 } : undefined}>
          <P>{n.read ? "" : "● "}{n.title}</P>
          <P small muted>{n.message}</P>
          <P small muted>{dateTime(n.createdAt)}</P>
        </Card>
      ))}
    </Screen>
  );
}
