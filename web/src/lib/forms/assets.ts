import type { FieldDef, Option } from "@/components/kit";
import { ASSET_CATEGORIES, ASSET_CONDITIONS, ASSET_STATUSES, OWNERSHIP_TYPES } from "@/lib/constants";
import { todayIST } from "@/lib/format";

export type Asset = {
  id: string; businessId: string; assetCode: string; assetName: string; assetCategory: string; totalQuantity: number; registrationNumber?: string;
  purchaseDate?: string; purchasePrice?: number; ownershipType: string; legalOwner?: string; currentCondition: string; insurancePolicyNumber?: string;
  insuranceExpiry?: string; usefulLifeMonths?: number; salvageValue?: number; accumulatedDepreciation: number; bookValue: number;
  nextMaintenanceDate?: string; status: string; purchaseApprovalId?: string; resaleValue?: number; resaleDate?: string;
};

export function assetFields(biz: Option[], expenses: Option[], a?: Asset): FieldDef[] {
  return [
    { name: "businessId", label: "Business", type: "select", options: biz, required: true, defaultValue: a?.businessId },
    { name: "assetName", label: "Asset name", required: true, defaultValue: a?.assetName },
    { name: "assetCategory", label: "Category", type: "select", options: ASSET_CATEGORIES, required: true, defaultValue: a?.assetCategory },
    { name: "totalQuantity", label: "Quantity", type: "number", required: true, defaultValue: a?.totalQuantity ?? 1 },
    { name: "registrationNumber", label: "Registration / serial number", defaultValue: a?.registrationNumber },
    { name: "purchaseDate", label: "Purchase date", type: "date", defaultValue: a?.purchaseDate ?? todayIST() },
    { name: "purchasePrice", label: "Purchase price (₹)", type: "number", defaultValue: a?.purchasePrice ?? "" },
    ...(a ? [] : [{ name: "purchaseExpenseId", label: "Approved purchase expense", type: "select" as const, options: expenses, raw: true,
      help: "Required when the price is above the delegated limit: link the approved ASSET_PURCHASE expense." }]),
    { name: "ownershipType", label: "Ownership", type: "select", options: OWNERSHIP_TYPES, defaultValue: a?.ownershipType ?? "COMPANY_OWNED" },
    { name: "legalOwner", label: "Legal owner", defaultValue: a?.legalOwner },
    { name: "currentCondition", label: "Condition", type: "select", options: ASSET_CONDITIONS, defaultValue: a?.currentCondition ?? "NEW" },
    { name: "insurancePolicyNumber", label: "Insurance policy no.", defaultValue: a?.insurancePolicyNumber },
    { name: "insuranceExpiry", label: "Insurance expiry", type: "date", defaultValue: a?.insuranceExpiry },
    { name: "usefulLifeMonths", label: "Useful life (months)", type: "number", defaultValue: a?.usefulLifeMonths ?? 60 },
    { name: "salvageValue", label: "Salvage value (₹)", type: "number", defaultValue: a?.salvageValue ?? 0 },
    { name: "nextMaintenanceDate", label: "Next maintenance", type: "date", defaultValue: a?.nextMaintenanceDate },
    ...(a ? [
      { name: "status", label: "Status", type: "select" as const, options: ASSET_STATUSES, defaultValue: a.status },
      { name: "resaleValue", label: "Resale value (₹, if sold)", type: "number" as const, defaultValue: a.resaleValue ?? "", showIf: (v: Record<string, unknown>) => v.status === "SOLD" },
      { name: "resaleDate", label: "Resale date", type: "date" as const, defaultValue: a.resaleDate, showIf: (v: Record<string, unknown>) => v.status === "SOLD" },
    ] : []),
  ];
}

