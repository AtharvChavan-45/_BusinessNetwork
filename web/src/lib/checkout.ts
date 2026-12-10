import { api } from "./api";
import type { OnlineOrder } from "./types";

declare global {
  interface Window {
    Razorpay?: new (opts: Record<string, unknown>) => { open: () => void };
  }
}

function loadRazorpay(): Promise<void> {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement("script");
    s.src = "https://checkout.razorpay.com/v1/checkout.js";
    s.onload = () => resolve();
    s.onerror = () => reject(new Error("Could not load the Razorpay checkout script"));
    document.body.appendChild(s);
  });
}

/**
 * Starts online payment for a booking. In sandbox mode (no gateway keys configured)
 * the backend simulates a successful payment; otherwise Razorpay Checkout opens and the
 * signed result is confirmed server-side.
 */
export async function payBookingOnline(bookingId: string, prefill?: { name?: string; email?: string; contact?: string }): Promise<"paid" | "opened"> {
  const key = typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : String(Date.now());
  const { data: order } = await api.post<OnlineOrder>(`/api/bookings/${bookingId}/pay-online`, null, { headers: { "Idempotency-Key": key } });
  if (order.sandbox) {
    await api.post(`/api/payments/${order.paymentId}/sandbox-complete`);
    return "paid";
  }
  await loadRazorpay();
  return new Promise((resolve, reject) => {
    const rz = new window.Razorpay!({
      key: order.publicKey,
      amount: order.amountPaise,
      currency: order.currency,
      order_id: order.orderId,
      name: "Friends Business Network",
      description: order.paymentNumber,
      prefill,
      handler: async (resp: { razorpay_order_id: string; razorpay_payment_id: string; razorpay_signature: string }) => {
        try {
          await api.post(`/api/payments/${order.paymentId}/confirm`, {
            orderId: resp.razorpay_order_id,
            gatewayPaymentId: resp.razorpay_payment_id,
            signature: resp.razorpay_signature,
          });
          resolve("paid");
        } catch (e) {
          reject(e);
        }
      },
      modal: { ondismiss: () => resolve("opened") },
    });
    rz.open();
  });
}
