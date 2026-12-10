"use client";

import { ActionButton, FormDialog } from "@/components/kit";
import { api, download } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { payBookingOnline } from "@/lib/checkout";
import { PAYMENT_METHODS } from "@/lib/constants";
import { useWorkerOptions } from "@/lib/lookups";
import type { Booking } from "@/lib/types";

/** Every action a user may take on a booking, filtered by role and booking state. */
export function BookingActions({ b, onDone, compact }: { b: Booking; onDone: () => void; compact?: boolean }) {
  const { hasRole, user } = useAuth();
  const staff = hasRole("ADMIN", "SUPER_ADMIN");
  const canTakePayment = hasRole("ADMIN", "SUPER_ADMIN", "ACCOUNTANT");
  const isCustomer = hasRole("CUSTOMER");
  const workers = useWorkerOptions(staff && !compact);
  const s = b.bookingStatus;
  const open = !["CANCELLED", "REJECTED", "COMPLETED"].includes(s);

  return (
    <>
      {staff && s === "QUOTE_REQUESTED" && (
        <FormDialog title={`Quote for ${b.bookingNumber}`} trigger="Set quote" triggerSize="xs" fields={[{ name: "amount", label: "Quoted amount (₹)", type: "number", required: true }]}
          onSubmit={(v) => api.post(`/api/bookings/${b.id}/quote`, v)} onDone={onDone} success="Quote sent" />
      )}
      {staff && s === "PENDING" && <ActionButton variant="default" run={() => api.post(`/api/bookings/${b.id}/approve`)} onDone={onDone} success="Booking confirmed">Confirm</ActionButton>}
      {staff && ["PENDING", "QUOTE_REQUESTED"].includes(s) && (
        <ActionButton variant="destructive" prompt="Reason for rejection" promptRequired run={(reason) => api.post(`/api/bookings/${b.id}/reject`, { reason })} onDone={onDone}>Reject</ActionButton>
      )}
      {staff && s === "CONFIRMED" && <ActionButton run={() => api.post(`/api/bookings/${b.id}/start`)} onDone={onDone} success="Service started">Start</ActionButton>}
      {staff && s === "IN_PROGRESS" && <ActionButton variant="default" run={() => api.post(`/api/bookings/${b.id}/complete`)} onDone={onDone} success="Booking completed">Complete</ActionButton>}
      {staff && !compact && ["CONFIRMED", "IN_PROGRESS", "PENDING"].includes(s) && (
        <FormDialog title="Assign worker" trigger="Assign worker" triggerVariant="outline" triggerSize="xs"
          fields={[{ name: "workerId", label: "Worker", type: "select", options: workers, required: true, raw: true }, { name: "description", label: "Work description", type: "textarea" }]}
          onSubmit={(v) => api.post(`/api/bookings/${b.id}/assignments`, v)} onDone={onDone} success="Worker assigned" />
      )}
      {canTakePayment && open && b.balanceDue > 0 && s !== "QUOTE_REQUESTED" && (
        <FormDialog title={`Record payment · ${b.bookingNumber}`} description="For cash, UPI, bank transfer or cheque received offline. Posts to the ledger." trigger="Record payment" triggerVariant="outline" triggerSize="xs"
          fields={[
            { name: "amount", label: "Amount (₹)", type: "number", required: true, defaultValue: b.balanceDue },
            { name: "paymentMethod", label: "Method", type: "select", options: PAYMENT_METHODS, required: true },
            { name: "reference", label: "Reference (UTR / cheque no.)" },
          ]}
          onSubmit={(v) => api.post(`/api/bookings/${b.id}/payments`, v, { headers: { "Idempotency-Key": crypto.randomUUID() } })} onDone={onDone} success="Payment recorded" />
      )}
      {isCustomer && b.customerName && open && b.balanceDue > 0 && !["QUOTE_REQUESTED"].includes(s) && (
        <ActionButton variant="default" run={() => payBookingOnline(b.id, { name: user?.fullName, email: user?.email })} onDone={onDone} success="Payment complete">Pay online</ActionButton>
      )}
      {["QUOTE_REQUESTED", "PENDING", "CONFIRMED"].includes(s) && (isCustomer || staff) && (
        <ActionButton variant="destructive" prompt="Why are you cancelling?" promptRequired run={(reason) => api.post(`/api/bookings/${b.id}/cancel`, { reason })} onDone={onDone} success="Booking cancelled">Cancel</ActionButton>
      )}
      {b.amountPaid > 0 && <ActionButton run={() => download(`/api/bookings/${b.id}/invoice`, `${b.bookingNumber}.pdf`)} success="Invoice downloaded">Invoice</ActionButton>}
    </>
  );
}
