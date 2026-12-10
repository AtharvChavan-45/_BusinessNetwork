import { NavigationContainer, DarkTheme, DefaultTheme } from "@react-navigation/native";
import { createNativeStackNavigator } from "@react-navigation/native-stack";
import { createBottomTabNavigator } from "@react-navigation/bottom-tabs";
import { StatusBar } from "expo-status-bar";
import { ActivityIndicator, Text, View, useColorScheme } from "react-native";
import { SafeAreaProvider } from "react-native-safe-area-context";
import { AuthProvider, useAuth, type Role } from "./src/lib/auth";
import type { RootStack } from "./src/lib/nav";
import ApprovalDetailScreen from "./src/screens/ApprovalDetailScreen";
import ApprovalsScreen from "./src/screens/ApprovalsScreen";
import BookingDetailScreen from "./src/screens/BookingDetailScreen";
import BookingsScreen from "./src/screens/BookingsScreen";
import DashboardScreen from "./src/screens/DashboardScreen";
import HoldingsScreen from "./src/screens/HoldingsScreen";
import LoginScreen from "./src/screens/LoginScreen";
import NotificationsScreen from "./src/screens/NotificationsScreen";
import PayScreen from "./src/screens/PayScreen";
import ProfileScreen from "./src/screens/ProfileScreen";
import ServiceDetailScreen from "./src/screens/ServiceDetailScreen";
import ServicesScreen from "./src/screens/ServicesScreen";
import WorkScreen from "./src/screens/WorkScreen";

const Stack = createNativeStackNavigator<RootStack>();
const Tab = createBottomTabNavigator();

type TabDef = { name: string; title: string; glyph: string; component: React.ComponentType; roles?: Role[] };
const STAFF: Role[] = ["SUPER_ADMIN", "ADMIN", "ACCOUNTANT"];
const TABS: TabDef[] = [
  { name: "Home", title: "Home", glyph: "⌂", component: DashboardScreen },
  { name: "Services", title: "Services", glyph: "☰", component: ServicesScreen, roles: ["CUSTOMER", "SUPER_ADMIN", "ADMIN"] },
  { name: "Bookings", title: "Bookings", glyph: "▦", component: BookingsScreen, roles: ["CUSTOMER", "SUPER_ADMIN", "ADMIN", "ACCOUNTANT"] },
  { name: "Work", title: "Work", glyph: "✓", component: WorkScreen, roles: ["WORKER"] },
  { name: "Pay", title: "Pay", glyph: "₹", component: PayScreen, roles: ["WORKER"] },
  { name: "Votes", title: "Votes", glyph: "✋", component: ApprovalsScreen, roles: ["SHAREHOLDER", ...STAFF] },
  { name: "Holdings", title: "Holdings", glyph: "◔", component: HoldingsScreen, roles: ["SHAREHOLDER"] },
  { name: "Me", title: "Me", glyph: "☺", component: ProfileScreen },
];

function Tabs() {
  const { role } = useAuth();
  const tabs = TABS.filter((t) => !t.roles || (role && t.roles.includes(role)));
  return (
    // Keyed by role so switching the active role rebuilds the tab set cleanly.
    <Tab.Navigator key={role ?? "none"}>
      {tabs.map((t) => (
        <Tab.Screen key={t.name} name={t.name} component={t.component}
          options={{ title: t.title, tabBarIcon: ({ color }) => <Text style={{ color, fontSize: 18 }} accessible={false}>{t.glyph}</Text> }} />
      ))}
    </Tab.Navigator>
  );
}

function Root() {
  const { user, ready } = useAuth();
  if (!ready) {
    return <View style={{ flex: 1, alignItems: "center", justifyContent: "center" }}><ActivityIndicator /></View>;
  }
  return (
    <Stack.Navigator>
      {!user ? (
        <Stack.Screen name="Login" component={LoginScreen} options={{ headerShown: false }} />
      ) : (
        <>
          <Stack.Screen name="Tabs" component={Tabs} options={{ headerShown: false }} />
          <Stack.Screen name="ServiceDetail" component={ServiceDetailScreen} options={({ route }) => ({ title: route.params.name ?? "Service" })} />
          <Stack.Screen name="BookingDetail" component={BookingDetailScreen} options={{ title: "Booking" }} />
          <Stack.Screen name="ApprovalDetail" component={ApprovalDetailScreen} options={{ title: "Approval" }} />
          <Stack.Screen name="Notifications" component={NotificationsScreen} />
        </>
      )}
    </Stack.Navigator>
  );
}

export default function App() {
  const scheme = useColorScheme();
  return (
    <SafeAreaProvider>
      <AuthProvider>
        <NavigationContainer theme={scheme === "dark" ? DarkTheme : DefaultTheme}>
          <Root />
        </NavigationContainer>
      </AuthProvider>
      <StatusBar style="auto" />
    </SafeAreaProvider>
  );
}
