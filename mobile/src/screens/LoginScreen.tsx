import { useState } from "react";
import { KeyboardAvoidingView, Platform, View } from "react-native";
import { Button, Card, ErrorText, Field, H1, P, Screen } from "../components/ui";
import { useAuth } from "../lib/auth";
import { API_URL, errorText } from "../lib/api";

// Fictional demo accounts created by the backend's dev-profile seeder (see README). Shown only when EXPO_PUBLIC_SHOW_DEMO_LOGINS=true (local development).
const DEMO = [
  ["Admin", "admin@fbn-demo.local"], ["Accountant", "accountant@fbn-demo.local"], ["Shareholder F1", "f1@fbn-demo.local"],
  ["Shareholder F3 + worker", "f3@fbn-demo.local"], ["Worker", "worker1@fbn-demo.local"], ["Customer", "customer1@fbn-demo.local"],
] as const;
const DEMO_PASSWORD = "Demo@1234";
const SHOW_DEMO = process.env.EXPO_PUBLIC_SHOW_DEMO_LOGINS === "true";

export default function LoginScreen() {
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const submit = async (e = email, p = password) => {
    setBusy(true);
    setErr(null);
    try {
      await login(e.trim(), p);
    } catch (x) {
      setErr(errorText(x));
    } finally {
      setBusy(false);
    }
  };

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <Screen>
        <View style={{ height: 24 }} />
        <H1>Friends Business Network</H1>
        <P muted>Sign in to manage bookings, work, votes and holdings.</P>
        <Card>
          <Field label="Email" value={email} onChangeText={setEmail} autoCapitalize="none" keyboardType="email-address" autoComplete="email" textContentType="username" />
          <Field label="Password" value={password} onChangeText={setPassword} secureTextEntry autoComplete="password" textContentType="password" onSubmitEditing={() => submit()} />
          <ErrorText>{err}</ErrorText>
          <Button title="Sign in" onPress={() => submit()} busy={busy} disabled={!email || !password} />
        </Card>
        {SHOW_DEMO && (
          <Card>
            <P small muted>Demo accounts (fictional seed data, password {DEMO_PASSWORD})</P>
            {DEMO.map(([name, mail]) => (
              <Button key={mail} variant="secondary" title={`Sign in as ${name}`} disabled={busy} onPress={() => { setEmail(mail); setPassword(DEMO_PASSWORD); submit(mail, DEMO_PASSWORD); }} />
            ))}
          </Card>
        )}
        <P small muted>Server: {API_URL}</P>
      </Screen>
    </KeyboardAvoidingView>
  );
}
