export type ServiceView = {
  id: string; businessId: string; businessName: string; businessCategory: string; serviceName: string; description: string;
  pricingType: string; priceLabel: string; minQuantity: number; unitLabel: string; status: string; maxBookableQuantity: number | null;
  images?: Photo[];
};
/** External photo with alt text and attribution (e.g. Wikimedia Commons). */
export type Photo = { url: string; alt: string; credit?: string | null; sourceUrl?: string | null };
export type CalendarDay = { date: string; status: "GREEN" | "YELLOW" | "RED" | "GREY"; available: number; maximum: number | null };
export type Quote = {
  total: number; bookable: boolean; requiresQuote: boolean; message?: string;
  lines: { serviceName: string; available: number; maximum: number | null; unlimited: boolean; price: { subtotal: number; explanation: string } }[];
};
export type Booking = {
  id: string; bookingNumber: string; customerName: string; businessName: string; serviceStart: string; serviceEnd: string;
  totalAmount: number; amountPaid: number; balanceDue: number; bookingStatus: string; paymentStatus: string; notes?: string; eventLocation?: string;
  items: { serviceId: string; serviceName: string; quantity: number; billableUnits: number; unitPrice: number; subtotal: number }[];
  assignments?: { id: string; workerName: string; status: string }[];
};
export type OnlineOrder = { paymentId: string; paymentNumber: string; gateway: string; sandbox: boolean; amountPaise: number };
export type ApprovalSummary = {
  id: string; type: string; title: string; description: string; amount?: number; requiredPercentage: number;
  approvalPercentage: number; rejectionPercentage: number; status: string; deadline: string; requestedByName?: string; statutoryNote?: string;
};
export type ApprovalDetail = {
  approval: ApprovalSummary;
  voters: { shareholderId: string; name: string; votingPower: number; choice?: string; comment?: string }[];
  myChoice?: string; canVote: boolean;
};
export type Assignment = {
  id: string; workDescription: string; workDate: string; scheduledStart?: string; scheduledEnd?: string; workStatus: string;
  hoursWorked?: number; tripsCompleted?: number; eventsCompleted?: number; rejectionReason?: string;
};
export type Salary = {
  id: string; periodStart: string; periodEnd: string; units: number; totalSalary: number; paymentStatus: string;
  components: { id: string; name: string; componentType: string; amount: number }[];
};
export type Notification = { id: string; title: string; message: string; type: string; read: boolean; createdAt: string };
