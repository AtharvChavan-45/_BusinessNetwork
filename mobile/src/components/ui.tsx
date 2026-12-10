import { ActivityIndicator, Pressable, RefreshControl, ScrollView, StyleSheet, Text, TextInput, View, type TextInputProps, type ViewStyle } from "react-native";
import { useTheme } from "../lib/theme";
import { label } from "../lib/format";

export function Screen({ children, refreshing, onRefresh }: { children: React.ReactNode; refreshing?: boolean; onRefresh?: () => void }) {
  const t = useTheme();
  return (
    <ScrollView
      style={{ backgroundColor: t.bg }}
      contentContainerStyle={{ padding: 16, gap: 12, paddingBottom: 40 }}
      refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} /> : undefined}
      keyboardShouldPersistTaps="handled"
    >
      {children}
    </ScrollView>
  );
}

export function Card({ children, style, onPress }: { children: React.ReactNode; style?: ViewStyle; onPress?: () => void }) {
  const t = useTheme();
  const s = [styles.card, { backgroundColor: t.card, borderColor: t.border }, style];
  return onPress ? (
    <Pressable onPress={onPress} style={({ pressed }) => [...s, pressed && { opacity: 0.7 }]} accessibilityRole="button">
      {children}
    </Pressable>
  ) : (
    <View style={s}>{children}</View>
  );
}

export function H1({ children }: { children: React.ReactNode }) {
  return <Text style={[styles.h1, { color: useTheme().text }]} accessibilityRole="header">{children}</Text>;
}
export function H2({ children }: { children: React.ReactNode }) {
  return <Text style={[styles.h2, { color: useTheme().text }]} accessibilityRole="header">{children}</Text>;
}
export function P({ children, muted, small }: { children: React.ReactNode; muted?: boolean; small?: boolean }) {
  const t = useTheme();
  return <Text style={{ color: muted ? t.muted : t.text, fontSize: small ? 12 : 14, lineHeight: small ? 16 : 20 }}>{children}</Text>;
}

export function Row({ left, right, sub }: { left: React.ReactNode; right?: React.ReactNode; sub?: React.ReactNode }) {
  const t = useTheme();
  return (
    <View style={{ flexDirection: "row", justifyContent: "space-between", alignItems: "center", gap: 8, paddingVertical: 4 }}>
      <View style={{ flex: 1 }}>
        <Text style={{ color: t.text, fontSize: 14 }}>{left}</Text>
        {sub ? <Text style={{ color: t.muted, fontSize: 12, marginTop: 2 }}>{sub}</Text> : null}
      </View>
      {typeof right === "string" || typeof right === "number" ? <Text style={{ color: t.text, fontWeight: "600" }}>{right}</Text> : right}
    </View>
  );
}

export function Stat({ title, value, hint }: { title: string; value: React.ReactNode; hint?: string }) {
  const t = useTheme();
  return (
    <Card style={{ flex: 1, minWidth: "45%" }}>
      <Text style={{ color: t.muted, fontSize: 11, textTransform: "uppercase", letterSpacing: 0.5 }}>{title}</Text>
      <Text style={{ color: t.text, fontSize: 20, fontWeight: "700", marginTop: 4 }}>{value}</Text>
      {hint ? <Text style={{ color: t.muted, fontSize: 11, marginTop: 2 }}>{hint}</Text> : null}
    </Card>
  );
}

export function Grid({ children }: { children: React.ReactNode }) {
  return <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 12 }}>{children}</View>;
}

const GOOD = ["ACTIVE", "APPROVED", "PAID", "COMPLETED", "CONFIRMED", "PROCESSED", "VERIFIED", "RESOLVED", "PRESENT", "SUCCESS", "RECORDED"];
const BAD = ["REJECTED", "CANCELLED", "FAILED", "ABSENT", "REFUNDED", "EXPIRED"];

export function Badge({ value }: { value?: string | null }) {
  const t = useTheme();
  if (!value) return null;
  const v = value.toUpperCase();
  const [fg, bg] = GOOD.some((g) => v.startsWith(g)) ? [t.good, t.goodBg] : BAD.some((b) => v.startsWith(b)) ? [t.bad, t.badBg] : [t.warn, t.warnBg];
  return (
    <View style={{ backgroundColor: bg, borderRadius: 999, paddingHorizontal: 8, paddingVertical: 2, alignSelf: "flex-start" }}>
      <Text style={{ color: fg, fontSize: 11, fontWeight: "600" }}>{label(value)}</Text>
    </View>
  );
}

export function Button({ title, onPress, variant = "primary", disabled, busy }: { title: string; onPress: () => void; variant?: "primary" | "secondary" | "outline" | "danger"; disabled?: boolean; busy?: boolean }) {
  const t = useTheme();
  const bg = variant === "primary" ? t.primary : variant === "secondary" ? t.secondary : variant === "danger" ? t.badBg : "transparent";
  const fg = variant === "primary" ? t.primaryText : variant === "secondary" ? t.secondaryText : variant === "danger" ? t.bad : t.text;
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled || busy}
      accessibilityRole="button"
      accessibilityState={{ disabled: !!(disabled || busy) }}
      style={({ pressed }) => [styles.button, { backgroundColor: bg, borderColor: variant === "outline" ? t.border : bg, opacity: disabled ? 0.5 : pressed ? 0.8 : 1 }]}
    >
      {busy ? <ActivityIndicator color={fg} /> : <Text style={{ color: fg, fontWeight: "600" }}>{title}</Text>}
    </Pressable>
  );
}

export function Field({ label: l, ...props }: TextInputProps & { label: string }) {
  const t = useTheme();
  return (
    <View style={{ gap: 4 }}>
      <Text style={{ color: t.muted, fontSize: 12 }}>{l}</Text>
      <TextInput
        placeholderTextColor={t.muted}
        accessibilityLabel={l}
        {...props}
        style={[styles.input, { color: t.text, borderColor: t.border, backgroundColor: t.card }, props.multiline && { borderRadius: 18, minHeight: 88, textAlignVertical: "top" }]}
      />
    </View>
  );
}

export function Loading() {
  return <ActivityIndicator style={{ marginTop: 24 }} />;
}
export function ErrorText({ children }: { children?: string | null }) {
  const t = useTheme();
  return children ? <Text style={{ color: t.bad, backgroundColor: t.badBg, padding: 10, borderRadius: 8 }}>{children}</Text> : null;
}
export function Empty({ children }: { children: string }) {
  return <P muted>{children}</P>;
}

export function Chips<T extends string>({ value, options, onChange }: { value: T; options: { value: T; label: string }[]; onChange: (v: T) => void }) {
  const t = useTheme();
  return (
    <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 8 }}>
      {options.map((o) => {
        const on = o.value === value;
        return (
          <Pressable key={o.value} onPress={() => onChange(o.value)} accessibilityRole="button" accessibilityState={{ selected: on }}
            style={{ paddingHorizontal: 12, paddingVertical: 6, borderRadius: 999, borderWidth: 1, borderColor: on ? t.primary : t.border, backgroundColor: on ? t.primary : "transparent" }}>
            <Text style={{ color: on ? t.primaryText : t.text, fontSize: 13 }}>{o.label}</Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: StyleSheet.hairlineWidth, borderRadius: 24, padding: 16, gap: 6, shadowColor: "#000", shadowOpacity: 0.05, shadowRadius: 20, shadowOffset: { width: 0, height: 4 }, elevation: 1 },
  h1: { fontSize: 28, fontWeight: "700", letterSpacing: -0.6 },
  h2: { fontSize: 17, fontWeight: "600", marginTop: 8 },
  button: { borderWidth: 1, borderRadius: 999, paddingVertical: 12, paddingHorizontal: 16, alignItems: "center", justifyContent: "center", minHeight: 44 },
  input: { borderWidth: 1, borderRadius: 999, paddingHorizontal: 12, paddingVertical: 10, fontSize: 15, minHeight: 44 },
});
