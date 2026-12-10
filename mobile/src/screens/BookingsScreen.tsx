import { Badge, Card, Empty, ErrorText, H1, Loading, P, Row, Screen } from "../components/ui";
import type { Page } from "../lib/api";
import { dateTime, money } from "../lib/format";
import { useNav } from "../lib/nav";
import type { Booking } from "../lib/types";
import { useApi } from "../lib/useApi";

/** Customers see their own bookings; staff see all (the API scopes by role). */
export default function BookingsScreen() {
  const nav = useNav();
  const q = useApi<Page<Booking>>("/api/bookings?size=100");
  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <H1>Bookings</H1>
      <ErrorText>{q.error}</ErrorText>
      {!q.data && q.loading && <Loading />}
      {q.data && q.data.content.length === 0 && <Empty>No bookings yet.</Empty>}
      {q.data?.content.map((b) => (
        <Card key={b.id} onPress={() => nav.navigate("BookingDetail", { id: b.id })}>
          <Row left={`${b.bookingNumber} · ${b.businessName}`} sub={`${dateTime(b.serviceStart)} · ${b.customerName}`} right={<Badge value={b.bookingStatus} />} />
          <P small muted>Total {money(b.totalAmount)} · Due {money(b.balanceDue)} · {b.paymentStatus.replace(/_/g, " ").toLowerCase()}</P>
        </Card>
      ))}
    </Screen>
  );
}
