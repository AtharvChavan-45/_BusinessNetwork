import { useState } from "react";
import { Alert } from "react-native";
import type { NativeStackScreenProps } from "@react-navigation/native-stack";
import { MonthCalendar } from "../components/MonthCalendar";
import { PhotoGallery } from "../components/Photos";
import { Button, Card, ErrorText, Field, H1, H2, Loading, P, Row, Screen } from "../components/ui";
import { api, errorText } from "../lib/api";
import { useAuth } from "../lib/auth";
import { date, istInstant, money, todayIST } from "../lib/format";
import type { RootStack } from "../lib/nav";
import { payBooking } from "../lib/pay";
import type { Booking, CalendarDay, Quote, ServiceView } from "../lib/types";
import { useApi } from "../lib/useApi";

type Props = NativeStackScreenProps<RootStack, "ServiceDetail">;

export default function ServiceDetailScreen({ route, navigation }: Props) {
  const { id } = route.params;
  const { user, has } = useAuth();
  const s = useApi<ServiceView>(`/api/public/services/${id}`);
  const [month, setMonth] = useState(todayIST().slice(0, 7));
  const cal = useApi<CalendarDay[]>(`/api/public/services/${id}/calendar?month=${month}`);
  const [day, setDay] = useState<string | null>(null);
  const [start, setStart] = useState("09:00");
  const [end, setEnd] = useState("18:00");
  const [qty, setQty] = useState("");
  const [location, setLocation] = useState("");
  const [quote, setQuote] = useState<Quote | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const canBook = has("CUSTOMER");

  if (!s.data) return <Screen>{s.error ? <ErrorText>{s.error}</ErrorText> : <Loading />}</Screen>;
  const svc = s.data;
  const quantity = Number(qty || svc.minQuantity || 1);
  const body = () => ({
    serviceStart: istInstant(day!, start), serviceEnd: istInstant(day!, end),
    items: [{ serviceId: svc.id, quantity }], eventLocation: location || null, notes: null,
  });
  const run = async (fn: () => Promise<void>) => {
    setBusy(true);
    setErr(null);
    try {
      await fn();
    } catch (e) {
      setErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };
  const book = () => run(async () => {
    const b = await api.post<Booking>("/api/bookings", body());
    cal.reload();
    setQuote(null);
    const pay = b.balanceDue > 0 && !quote?.requiresQuote;
    Alert.alert(`Booking ${b.bookingNumber} created`, pay ? `Pay ${money(b.balanceDue)} now?` : "The business will confirm it shortly.",
      pay ? [
        { text: "Later", onPress: () => navigation.replace("BookingDetail", { id: b.id }) },
        { text: "Pay now", onPress: async () => {
          try {
            Alert.alert(await payBooking(b.id));
          } catch (e) {
            Alert.alert("Payment failed", errorText(e));
          }
          navigation.replace("BookingDetail", { id: b.id });
        } },
      ] : [{ text: "OK", onPress: () => navigation.replace("BookingDetail", { id: b.id }) }]);
  });

  return (
    <Screen refreshing={cal.loading} onRefresh={() => { s.reload(); cal.reload(); }}>
      <H1>{svc.serviceName}</H1>
      {!!svc.images?.length && <PhotoGallery photos={svc.images} />}
      <P muted>{svc.businessName} · {svc.priceLabel}</P>
      {!!svc.description && <P>{svc.description}</P>}
      {svc.minQuantity > 1 && <P small muted>Minimum {svc.minQuantity} {svc.unitLabel}</P>}
      <Card>
        <MonthCalendar month={month} days={cal.data ?? []} selected={day} onMonth={(m) => { setMonth(m); setDay(null); }} onSelect={(d) => { setDay(d); setQuote(null); }} />
      </Card>
      <ErrorText>{cal.error}</ErrorText>
      {day && (
        <Card>
          <H2>Book for {date(day)}</H2>
          {!user || !canBook ? (
            <P muted>Sign in with a customer account to book. Staff can book for customers in the web app.</P>
          ) : (
            <>
              <Field label="Start time (HH:MM, IST)" value={start} onChangeText={(v) => { setStart(v); setQuote(null); }} />
              <Field label="End time (HH:MM, IST)" value={end} onChangeText={(v) => { setEnd(v); setQuote(null); }} />
              <Field label={`Quantity (${svc.unitLabel || "units"})`} value={qty} placeholder={String(svc.minQuantity || 1)} keyboardType="number-pad" onChangeText={(v) => { setQty(v); setQuote(null); }} />
              <Field label="Event location (optional)" value={location} onChangeText={setLocation} />
              <ErrorText>{err}</ErrorText>
              {quote && (
                <Card>
                  {quote.lines.map((l, i) => <Row key={i} left={l.serviceName} sub={l.price.explanation} right={money(l.price.subtotal)} />)}
                  <Row left="Total" right={quote.requiresQuote ? "Quote on request" : money(quote.total)} />
                  {quote.message && <P small muted>{quote.message}</P>}
                </Card>
              )}
              {!quote ? (
                <Button title="Check price" busy={busy} onPress={() => run(async () => setQuote(await api.post<Quote>("/api/bookings/quote", body())))} />
              ) : (
                <Button title={quote.requiresQuote ? "Request booking" : "Book"} busy={busy} disabled={!quote.bookable} onPress={book} />
              )}
            </>
          )}
        </Card>
      )}
    </Screen>
  );
}
