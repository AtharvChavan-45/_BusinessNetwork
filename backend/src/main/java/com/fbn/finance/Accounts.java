package com.fbn.finance;

/** System chart-of-accounts codes (see V6 migration). */
public final class Accounts {
    private Accounts() {}
    public static final String CASH = "1000", BANK = "1010", UPI = "1020", GATEWAY = "1030", RECEIVABLE = "1100",
            FIXED_ASSETS = "1200", ACCUMULATED_DEPRECIATION = "1210",
            PAYABLE = "2000", SALARIES_PAYABLE = "2100", DIVIDEND_PAYABLE = "2200", TDS_PAYABLE = "2300",
            SHAREHOLDER_LOANS = "2400", SHARE_APPLICATION_MONEY = "2500", TAX_PROVISION = "2700",
            SHARE_CAPITAL = "3000", SECURITIES_PREMIUM = "3100", RETAINED_EARNINGS = "3200", GENERAL_RESERVE = "3300",
            SERVICE_REVENUE = "4000", OTHER_INCOME = "4100", REFUNDS = "4900",
            SALARIES = "5000", MAINTENANCE = "5100", DEPRECIATION = "5200", FUEL = "5300", RENT = "5400", UTILITIES = "5500",
            SUPPLIES = "5600", TRANSPORT = "5700", PROFESSIONAL_FEES = "5800", INSURANCE = "5810", MARKETING = "5820",
            TAXES_AND_FEES = "5830", OTHER_EXPENSES = "5900", INCOME_TAX = "6000";

    public static String forExpenseCategory(String category) {
        return switch (category) {
            case "ASSET_PURCHASE" -> FIXED_ASSETS;
            case "MAINTENANCE" -> MAINTENANCE;
            case "FUEL" -> FUEL;
            case "RENT" -> RENT;
            case "UTILITIES" -> UTILITIES;
            case "SUPPLIES" -> SUPPLIES;
            case "TRANSPORT" -> TRANSPORT;
            case "PROFESSIONAL_FEES" -> PROFESSIONAL_FEES;
            case "INSURANCE" -> INSURANCE;
            case "MARKETING" -> MARKETING;
            case "TAXES_AND_FEES" -> TAXES_AND_FEES;
            default -> OTHER_EXPENSES;
        };
    }
}
