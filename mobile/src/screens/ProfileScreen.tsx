import { Badge, Button, Card, Chips, H1, P, Row, Screen } from "../components/ui";
import { API_URL } from "../lib/api";
import { ROLE_LABEL, ROLE_ORDER, useAuth } from "../lib/auth";
import { useNav } from "../lib/nav";
import { useApi } from "../lib/useApi";

export default function ProfileScreen() {
  const { user, role, setRole, logout } = useAuth();
  const nav = useNav();
  const unread = useApi<{ count: number }>("/api/notifications/unread-count");
  if (!user) return null;
  const roles = ROLE_ORDER.filter((r) => user.roles.includes(r));
  return (
    <Screen refreshing={unread.loading} onRefresh={unread.reload}>
      <H1>{user.fullName}</H1>
      <Card>
        <Row left="Email" right={<P>{user.email}</P>} />
        {user.phone ? <Row left="Phone" right={<P>{user.phone}</P>} /> : null}
        <Row left="Status" right={<Badge value={user.status} />} />
      </Card>
      {roles.length > 1 && role && (
        <Card>
          <P small muted>Active role (changes tabs and dashboard)</P>
          <Chips value={role} onChange={setRole} options={roles.map((r) => ({ value: r, label: ROLE_LABEL[r] }))} />
        </Card>
      )}
      <Button variant="outline" title={`Notifications${unread.data?.count ? ` (${unread.data.count} unread)` : ""}`} onPress={() => nav.navigate("Notifications")} />
      <Button variant="danger" title="Sign out" onPress={logout} />
      <P small muted>Server: {API_URL}. Profile and password changes are in the web app.</P>
    </Screen>
  );
}
