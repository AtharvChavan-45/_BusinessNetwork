"use client";

import Link from "next/link";
import { useState } from "react";
import { Loader2 } from "lucide-react";
import { api, errorMessage } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { payBookingOnline } from "@/lib/checkout";
import { date as fmtDate, istLocalToInstant, money } from "@/lib/format";
import type { Booking, Quote, ServiceView } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { ErrorBox, Notice, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { LinkButton } from "@/components/link-button";
import { useT } from "@/lib/i18n";

/** Suggested default times per pricing model (IST). */
function defaults(pricingType: string) {
  switch (pricingType) {
    case "FULL_DAY":
    case "PER_EVENT":
      return { start: "08:00", end: "20:00" };
    case "HALF_DAY":
      return { start: "08:00", end: "13:00" };
    default:
      return { start: "09:00", end: "12:00" };
  }
}

export function BookingPanel({ service, date }: { service: ServiceView; date: string | null }) {
  const { user, hasRole } = useAuth();
  const { t } = useT();
  const d = defaults(service.pricingType);
  const [startTime, setStartTime] = useState(d.start);
  const [endDate, setEndDate] = useState<string>("");
  const [endTime, setEndTime] = useState(d.end);
  const [qty, setQty] = useState(String(service.minQuantity || 1));
  const [notes, setNotes] = useState("");
  const [location, setLocation] = useState("");
  const [customerId, setCustomerId] = useState("");
  const [quote, setQuote] = useState<Quote | null>(null);
  const [booking, setBooking] = useState<Booking | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const isStaff = hasRole("ADMIN", "SUPER_ADMIN");
  const canBook = hasRole("CUSTOMER") || isStaff;
  const customers = useFetch<{ content: { id: string; fullName: string; customerCode: string }[] }>(isStaff ? "/api/customers?size=200" : null);

  if (!date) {
    return <p className="text-sm text-muted-foreground">{t("Select a date on the calendar to check prices and book.")}</p>;
  }
  if (!user) {
    return (
      <div className="space-y-3">
        <p className="text-sm">{t("Selected:")} <strong>{fmtDate(date)}</strong></p>
        <p className="text-sm text-muted-foreground">{t("Sign in as a customer to see an exact quote and book.")}</p>
        <LinkButton href={`/login?next=${encodeURIComponent(`/services/${service.id}`)}`}>{t("Sign in to book")}</LinkButton>
      </div>
    );
  }
  if (!canBook) {
    return <Notice>{t("Your roles cannot create bookings. Sign in with a customer account to book.")}</Notice>;
  }

  const body = () => ({
    customerId: isStaff && customerId ? customerId : null,
    serviceStart: istLocalToInstant(`${date}T${startTime}`),
    serviceEnd: istLocalToInstant(`${endDate || date}T${endTime}`),
    items: [{ serviceId: service.id, quantity: Number(qty) || 1 }],
    notes: notes || null,
    eventLocation: location || null,
  });

  const getQuote = async () => {
    setBusy(true);
    setErr(null);
    setBooking(null);
    try {
      const { data } = await api.post<Quote>("/api/bookings/quote", body());
      setQuote(data);
    } catch (e) {
      setQuote(null);
      setErr(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const book = async () => {
    setBusy(true);
    setErr(null);
    try {
      const { data } = await api.post<Booking>("/api/bookings", body());
      setBooking(data);
      setQuote(null);
    } catch (e) {
      setErr(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const pay = async () => {
    if (!booking) return;
    setBusy(true);
    setErr(null);
    try {
      const r = await payBookingOnline(booking.id, { name: user.fullName, email: user.email, contact: user.phone });
      const { data } = await api.get<Booking>(`/api/bookings/${booking.id}`);
      setBooking(data);
      if (r === "opened") setErr("Payment window closed before completion.");
    } catch (e) {
      setErr(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  if (booking) {
    return (
      <div className="space-y-3">
        <div className="rounded-lg border p-4">
          <div className="text-sm text-muted-foreground">{t("Booking created")}</div>
          <div className="mt-1 text-lg font-semibold">{booking.bookingNumber}</div>
          <div className="mt-2 flex flex-wrap gap-2">
            <StatusBadge value={booking.bookingStatus} />
            <StatusBadge value={booking.paymentStatus} />
          </div>
          <div className="mt-3 text-sm">Total {money(booking.totalAmount)} · Paid {money(booking.amountPaid)} · Due {money(booking.balanceDue)}</div>
        </div>
        {booking.bookingStatus === "QUOTE_REQUESTED" && <Notice>{t("The team will send you a custom quote. You will be notified.")}</Notice>}
        {booking.balanceDue > 0 && !["CANCELLED", "REJECTED", "QUOTE_REQUESTED"].includes(booking.bookingStatus) && hasRole("CUSTOMER") && (
          <Button onClick={pay} disabled={busy}>
            {busy && <Loader2 className="animate-spin" />} Pay {money(booking.balanceDue)} online
          </Button>
        )}
        {err && <ErrorBox message={err} />}
        <LinkButton variant="outline" href={hasRole("CUSTOMER") ? "/app/my/bookings" : "/app/bookings"}>{t("View my bookings")}</LinkButton>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <p className="text-sm">{t("Start date:")} <strong>{fmtDate(date)}</strong> <span className="text-muted-foreground">{t("(times are India Standard Time)")}</span></p>
      <div className="grid grid-cols-2 gap-3">
        <div className="space-y-1.5">
          <Label htmlFor="st">{t("Start time")}</Label>
          <Input id="st" type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="qty">{t("Quantity")}{service.unitLabel && service.unitLabel !== "unit" ? ` (${service.unitLabel})` : ""}</Label>
          <Input id="qty" type="number" min={service.minQuantity || 1} value={qty} onChange={(e) => setQty(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ed">{t("End date")}</Label>
          <Input id="ed" type="date" min={date} value={endDate || date} onChange={(e) => setEndDate(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="et">{t("End time")}</Label>
          <Input id="et" type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
        </div>
      </div>
      {isStaff && (
        <div className="space-y-1.5">
          <Label htmlFor="cust">{t("Book for customer")}</Label>
          <select id="cust" className={selectClass} value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
            <option value="">{t("Select…")}</option>
            {(customers.data?.content ?? []).map((c) => (
              <option key={c.id} value={c.id}>{c.customerCode} · {c.fullName}</option>
            ))}
          </select>
        </div>
      )}
      <div className="space-y-1.5">
        <Label htmlFor="loc">{t("Location")}</Label>
        <Input id="loc" value={location} placeholder={t("Village / farm / venue")} onChange={(e) => setLocation(e.target.value)} />
      </div>
      <div className="space-y-1.5">
        <Label htmlFor="notes">{t("Notes")}</Label>
        <Textarea id="notes" value={notes} onChange={(e) => setNotes(e.target.value)} />
      </div>
      <Button variant="outline" onClick={getQuote} disabled={busy}>
        {busy && <Loader2 className="animate-spin" />} {t("Check price & availability")}
      </Button>
      {quote && (
        <div className="space-y-2 rounded-lg border p-4 text-sm">
          {quote.lines.map((l) => (
            <div key={l.serviceId}>
              <div className="flex justify-between gap-2">
                <span>{l.serviceName}</span>
                <span className="font-medium tabular-nums">{money(l.price.subtotal)}</span>
              </div>
              <div className="text-xs text-muted-foreground">{l.price.explanation}</div>
              <div className="text-xs text-muted-foreground">{l.unlimited ? t("No asset limit") : t("{a} of {m} available for this time", { a: l.available, m: l.maximum ?? "?" })}</div>
            </div>
          ))}
          <div className="flex justify-between border-t pt-2 font-semibold">
            <span>{t("Total")}</span>
            <span className="tabular-nums">{quote.requiresQuote ? t("Custom quote") : money(quote.total)}</span>
          </div>
          {!quote.bookable && <ErrorBox message={quote.message || "Not available for the selected time."} />}
          {quote.bookable && (
            <Button className="w-full" onClick={book} disabled={busy || (isStaff && !hasRole("CUSTOMER") && !customerId)}>
              {busy && <Loader2 className="animate-spin" />} {quote.requiresQuote ? t("Request quote") : t("Confirm booking")}
            </Button>
          )}
        </div>
      )}
      {err && <ErrorBox message={err} />}
      <p className="text-xs text-muted-foreground">
        {t("By booking you agree to the cancellation and refund policy. Need help?")} <Link className="underline" href="/app/complaints">{t("Contact support")}</Link>.
      </p>
    </div>
  );
}
