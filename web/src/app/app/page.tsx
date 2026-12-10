"use client";

import { useAuth } from "@/lib/auth";
import { AdminDashboard } from "@/components/dashboards/admin";
import { AccountantDashboard } from "@/components/dashboards/accountant";
import { ShareholderDashboard } from "@/components/dashboards/shareholder";
import { WorkerDashboard } from "@/components/dashboards/worker";
import { CustomerDashboard } from "@/components/dashboards/customer";

export default function DashboardPage() {
  const { activeRole } = useAuth();
  switch (activeRole) {
    case "SUPER_ADMIN":
    case "ADMIN":
      return <AdminDashboard />;
    case "ACCOUNTANT":
      return <AccountantDashboard />;
    case "SHAREHOLDER":
      return <ShareholderDashboard />;
    case "WORKER":
      return <WorkerDashboard />;
    case "CUSTOMER":
      return <CustomerDashboard />;
    default:
      return null;
  }
}
