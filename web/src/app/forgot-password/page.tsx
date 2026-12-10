"use client";

import Link from "next/link";
import { T } from "@/lib/i18n";
import { AuthForm, AuthLayout } from "@/components/auth-card";
import { api } from "@/lib/api";

export default function ForgotPasswordPage() {
  return (
    <AuthLayout>
      <AuthForm
        title="Reset your password"
        description="We will email a reset link if the address belongs to an account."
        submitLabel="Send reset link"
        fields={[{ name: "email", label: "Email", type: "email", required: true }]}
        onSubmit={async (v) => {
          await api.post("/api/auth/forgot-password", v);
          return <p><T>If an account exists for that email, a reset link has been sent. The link expires shortly, so use it soon.</T></p>;
        }}
        footer={<Link href="/login" className="underline"><T>Back to sign in</T></Link>}
      />
    </AuthLayout>
  );
}
