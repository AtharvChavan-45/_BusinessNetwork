import { useState } from "react";
import { Alert } from "react-native";
import type { NativeStackScreenProps } from "@react-navigation/native-stack";
import { Badge, Button, Card, ErrorText, Field, H1, H2, Loading, P, Row, Screen } from "../components/ui";
import { api, errorText } from "../lib/api";
import { useAuth } from "../lib/auth";
import { dateTime, money, num } from "../lib/format";
import type { RootStack } from "../lib/nav";
import { payBooking } from "../lib/pay";
import type { Booking } from "../lib/types";
import { useApi } from "../lib/useApi";

type Props = NativeStackScreenProps<RootStack, "BookingDetail">;
const CANCELLABLE = ["QUOTE_REQUESTED", "PENDING", "CONFIRMED"];
const CLOSED = ["CANCELLED", "REJECTED", "COMPLETED"];

export default function BookingDetailScreen({ route }: Props) {
  const { id } = route.params;
  const { has } = useAuth();
  const q = useApi<Booking>(`/api/bookings/${id}`);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const staff = has("ADMIN", "SUPER_ADMIN");

  const act = async (fn: () => Promise<unknown>, done: string) => {
    setBusy(true);
    try {
      const r = await fn();
      Alert.alert(typeof r === "string" ? r : done);
      q.reload();
    } catch (e) {
      Alert.alert("Could not complete", errorText(e));
    } finally {
      setBusy(false);
    }
  };
  const confirm = (title: string, fn: () => void) => Alert.alert(title, undefined, [{ text: "No", style: "cancel" }, { text: "Yes", style: "destructive", onPress: fn }]);

  if (!q.data) return <Screen>{q.error ? <ErrorText>{q.error}</ErrorText> : <Loading />}</Screen>;
  const b = q.data;
  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <H1>{b.bookingNumber}</H1>
      <Row left={b.businessName} sub={`${dateTime(b.serviceStart)} – ${dateTime(b.serviceEnd)}`} right={<Badge value={b.bookingStatus} />} />
      {b.eventLocation ? <P muted>At {b.eventLocation}</P> : null}
      <Card>
        {b.items.map((i) => <Row key={i.serviceId} left={`${i.serviceName} × ${num(i.quantity)}`} sub={`${num(i.billableUnits)} units × ${money(i.unitPrice)}`} right={money(i.subtotal)} />)}
        <Row left="Total" right={money(b.totalAmount)} />
        <Row left="Paid" right={money(b.amountPaid)} />
        <Row left="Balance due" right={money(b.balanceDue)} />
        <Badge value={b.paymentStatus} />
      </Card>
      {b.assignments && b.assignments.length > 0 && (
        <Card>
          <H2>Workers</H2>
          {b.assignments.map((a) => <Row key={a.id} left={a.workerName} right={<Badge value={a.status} />} />)}
        </Card>
      )}
      {has("CUSTOMER") && b.balanceDue > 0 && !CLOSED.includes(b.bookingStatus) && b.bookingStatus !== "QUOTE_REQUESTED" && (
        <Button title={`Pay ${money(b.balanceDue)} online`} busy={busy} onPress={() => act(() => payBooking(b.id), "Paid")} />
      )}
      {staff && b.bookingStatus === "PENDING" && (
        <Button title="Confirm booking" busy={busy} onPress={() => act(() => api.post(`/api/bookings/${b.id}/approve`), "Confirmed")} />
      )}
      {staff && b.bookingStatus === "CONFIRMED" && <Button title="Start service" busy={busy} onPress={() => act(() => api.post(`/api/bookings/${b.id}/start`), "Started")} />}
      {staff && b.bookingStatus === "IN_PROGRESS" && <Button title="Mark completed" busy={busy} onPress={() => act(() => api.post(`/api/bookings/${b.id}/complete`), "Completed")} />}
      {CANCELLABLE.includes(b.bookingStatus) && (has("CUSTOMER") || staff) && (
        <Card>
          <Field label={staff && ["PENDING", "QUOTE_REQUESTED"].includes(b.bookingStatus) ? "Reason (for reject / cancel)" : "Cancellation reason"} value={reason} onChangeText={setReason} />
          {staff && ["PENDING", "QUOTE_REQUESTED"].includes(b.bookingStatus) && (
            <Button variant="danger" title="Reject" disabled={!reason} busy={busy} onPress={() => confirm("Reject this booking?", () => act(() => api.post(`/api/bookings/${b.id}/reject`, { reason }), "Rejected"))} />
          )}
          <Button variant="outline" title="Cancel booking" disabled={!reason} busy={busy} onPress={() => confirm("Cancel this booking?", () => act(() => api.post(`/api/bookings/${b.id}/cancel`, { reason }), "Cancelled"))} />
          <P small muted>Refunds for paid cancellations follow the refund policy and are processed by the accounts team.</P>
        </Card>
      )}
    </Screen>
  );
}
