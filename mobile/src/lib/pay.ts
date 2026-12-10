import { api } from "./api";
import type { OnlineOrder } from "./types";

/**
 * Online payment for a booking. In sandbox mode (no gateway keys on the server) the backend
 * simulates success. A live gateway needs the Razorpay React Native SDK (a native module, so a
 * development build): until that is added, the app says so instead of pretending to pay.
 */
export async function payBooking(bookingId: string): Promise<string> {
  const order = await api.post<OnlineOrder>(`/api/bookings/${bookingId}/pay-online`);
  if (order.sandbox) {
    await api.post(`/api/payments/${order.paymentId}/sandbox-complete`);
    return `Sandbox payment ${order.paymentNumber} completed (no real money moved).`;
  }
  throw new Error("Live gateway checkout is available in the web app. Mobile live checkout needs the Razorpay native SDK (see README).");
}
