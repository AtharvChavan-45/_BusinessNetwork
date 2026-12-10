export type ServiceView = {
  id: string; businessId: string; businessName: string; businessCategory: string; serviceName: string; description: string;
  pricingType: string; priceLabel: string; minQuantity: number; unitLabel: string; status: string; maxBookableQuantity: number | null;
  hourlyRate?: number; halfDayRate?: number; fullDayRate?: number; tripRate?: number; eventRate?: number; unitRate?: number; customPricingNote?: string;
  assets: { assetId: string; assetName: string; totalQuantity: number; quantityRequired: number }[];
  images?: Photo[];
};

/** External photo with alt text and attribution (e.g. Wikimedia Commons). */
export type Photo = { url: string; alt: string; credit?: string | null; sourceUrl?: string | null };

export type Business = { id: string; businessName: string; businessCategory: string; description: string; status: string; startDate?: string; initialBudget?: number; imageUrl?: string | null; images?: Photo[] };

export type Booking = {
  id: string; bookingNumber: string; customerId: string; customerName: string; customerPhone: string; businessId: string; businessName: string;
  serviceStart: string; serviceEnd: string; totalAmount: number; amountPaid: number; amountRefunded: number; balanceDue: number;
  bookingStatus: string; paymentStatus: string; notes?: string; eventLocation?: string; cancellationReason?: string; createdAt: string;
  items: { serviceId: string; serviceName: string; pricingType: string; quantity: number; billableUnits: number; unitPrice: number; subtotal: number }[];
  assignments?: { id: string; workerId: string; workerName: string; employeeCode: string; status: string; assignedAt: string }[];
};

export type Quote = {
  serviceStart: string; serviceEnd: string; total: number; bookable: boolean; requiresQuote: boolean; message?: string;
  lines: { serviceId: string; serviceName: string; available: number; maximum: number | null; unlimited: boolean;
    price: { pricingType: string; unitPrice: number; billableUnits: number; quantity: number; subtotal: number; explanation: string; requiresQuote: boolean } }[];
};

export type OnlineOrder = { paymentId: string; paymentNumber: string; gateway: string; orderId: string; publicKey: string; amountPaise: number; currency: string; sandbox: boolean };

export type ApprovalSummary = {
  id: string; type: string; referenceId: string; title: string; description: string; amount?: number; requiredPercentage: number;
  approvalPercentage: number; rejectionPercentage: number; status: string; recordDate: string; deadline: string; createdAt: string;
  completedAt?: string; requestedByName?: string; statutoryNote?: string;
};

export type ApprovalDetail = {
  approval: ApprovalSummary;
  voters: { shareholderId: string; shareholderCode: string; name: string; votingShares: number; votingPower: number; choice?: string; comment?: string; votedAt?: string }[];
  history: { action: string; fromStatus?: string; toStatus?: string; details?: string; actor?: string; createdAt: string }[];
  myChoice?: string;
  canVote: boolean;
};
