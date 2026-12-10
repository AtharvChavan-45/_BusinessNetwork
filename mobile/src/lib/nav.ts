import { useNavigation } from "@react-navigation/native";
import type { NativeStackNavigationProp } from "@react-navigation/native-stack";

export type RootStack = {
  Login: undefined;
  Tabs: undefined;
  ServiceDetail: { id: string; name?: string };
  BookingDetail: { id: string };
  ApprovalDetail: { id: string };
  Notifications: undefined;
};
export const useNav = () => useNavigation<NativeStackNavigationProp<RootStack>>();
