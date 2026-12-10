"use client";

import Link from "next/link";
import { AuthForm, AuthLayout } from "@/components/auth-card";
import { api } from "@/lib/api";
import { T } from "@/lib/i18n";

export default function SignupPage() {
  return (
    <AuthLayout>
      <AuthForm
        title="Create a customer account"
        description="Book services, pay online and track your bookings."
        submitLabel="Create account"
        fields={[
          { name: "fullName", label: "Full name", required: true },
          { name: "email", label: "Email", type: "email", required: true },
          { name: "phone", label: "Mobile number", placeholder: "10-digit Indian mobile", required: true },
          { name: "address", label: "Village / address", type: "textarea" },
          { name: "password", label: "Password", type: "password", required: true, help: "8–72 characters, including letters and numbers." },
        ]}
        onSubmit={async (v) => {
          await api.post("/api/auth/signup", v);
          return (
            <>
              <p><T>Your account was created. If email verification is enabled, check your inbox for an activation link.</T></p>
              <Link href="/login" className="underline"><T>Go to sign in</T></Link>
            </>
          );
        }}
        footer={<><T>Already registered?</T> <Link href="/login" className="underline"><T>Sign in</T></Link></>}
      />
    </AuthLayout>
  );
}
