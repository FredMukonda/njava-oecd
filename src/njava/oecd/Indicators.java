package njava.oecd;

/** The ready-made indicators of {@link OECD#get}: dataset, key, frequencies, description and unit. */
final class Indicators {
    private Indicators() {}

    static void register() {
        String prices = "OECD.SDD.TPS,DSD_PRICES@DF_PRICES_ALL", kei = "OECD.SDD.STES,DSD_KEI@DF_KEI", fin = "OECD.SDD.STES,DSD_STES@DF_FINMARK",
                cli = "OECD.SDD.STES,DSD_STES@DF_CLI", ind = "OECD.SDD.STES,DSD_STES@DF_INDSERV", une = "OECD.SDD.TPS,DSD_LFS@DF_IALFS_UNE_M",
                emp = "OECD.SDD.TPS,DSD_LFS@DF_IALFS_EMP_WAP_Q", house = "OECD.ECO.MPD,DSD_AN_HOUSE_PRICES@DF_HOUSE_PRICES",
                eo = "OECD.ECO.MAD,DSD_EO@DF_EO", tax = "OECD.CTP.TPS,DSD_REV_COMP_GLOBAL@DF_RSGLOBAL";
        // prices
        OECD.define("inflation", prices, "{c}.{f}.N.CPI.PA._T.N.GY", "MQA", "Consumer price inflation, on a year ago", "%");
        OECD.define("core_inflation", prices, "{c}.{f}.N.CPI.PA._TXCP01_NRG.N.GY", "MQA", "Inflation without food and energy, on a year ago", "%");
        OECD.define("food_inflation", prices, "{c}.{f}.N.CPI.PA.CP01.N.GY", "MQA", "Food price inflation, on a year ago", "%");
        OECD.define("cpi", prices, "{c}.{f}.N.CPI.IX._T.N._Z", "MQA", "Consumer price index", "index");
        // activity
        OECD.define("growth", kei, "{c}.{f}.B1GQ_Q.GR._T.Y.GY", "QA", "Real GDP growth, on a year ago", "%");
        OECD.define("growth_qoq", kei, "{c}.{f}.B1GQ_Q.GR._T.Y.G1", "Q", "Real GDP growth, on the quarter before", "%");
        OECD.define("consumption", kei, "{c}.{f}.P3_S1M_Q.GR._T.Y.GY", "QA", "Household consumption growth, on a year ago", "%");
        OECD.define("investment", kei, "{c}.{f}.P51G_Q.GR._T.Y.GY", "QA", "Fixed investment growth, on a year ago", "%");
        OECD.define("industrial_production", ind, "{c}.{f}.PRVM.IX.BTE.Y._Z._Z.N", "MQA", "Industrial production, seasonally adjusted", "index");
        OECD.define("retail_sales", ind, "{c}.{f}.TOVM.IX.G47.Y._Z._Z.N", "MQA", "Retail trade volume, seasonally adjusted", "index");
        OECD.define("cli", cli, "{c}.{f}.LI.IX._Z.AA.IX._Z.H", "M", "Composite leading indicator (100 = trend)", "index");
        OECD.define("business_confidence", cli, "{c}.{f}.BCICP.IX._Z.AA.IX._Z.H", "M", "Business confidence (100 = average)", "index");
        OECD.define("consumer_confidence", cli, "{c}.{f}.CCICP.IX._Z.AA.IX._Z.H", "M", "Consumer confidence (100 = average)", "index");
        // work
        OECD.define("unemployment", une, "{c}.UNE_LF_M.PT_LF_SUB._Z.Y._T.Y_GE15._Z.{f}", "MQA", "Unemployment rate, seasonally adjusted", "%");
        OECD.define("youth_unemployment", une, "{c}.UNE_LF_M.PT_LF_SUB._Z.Y._T.Y15T24._Z.{f}", "MQA", "Unemployment rate, ages 15 to 24", "%");
        OECD.define("employment", emp, "{c}.EMP_WAP.PT_WAP_SUB._Z.Y._T.Y15T64._Z.{f}", "QA", "Employment rate, ages 15 to 64", "%");
        OECD.define("wages", kei, "{c}.{f}.H_EARN.GR.C.Y.GY", "MQA", "Hourly earnings growth, manufacturing", "%");
        // money and markets
        OECD.define("overnight_rate", fin, "{c}.{f}.IRSTCI.PA._Z._Z._Z._Z.N", "MQA", "Overnight interest rate", "% a year");
        OECD.define("short_rate", fin, "{c}.{f}.IR3TIB.PA._Z._Z._Z._Z.N", "MQA", "3-month interest rate", "% a year");
        OECD.define("long_rate", fin, "{c}.{f}.IRLT.PA._Z._Z._Z._Z.N", "MQA", "10-year government bond yield", "% a year");
        OECD.define("share_prices", fin, "{c}.{f}.SHARE.IX._Z._Z._Z._Z.N", "MQA", "Share prices", "index");
        OECD.define("reer", fin, "{c}.{f}.CCRE.IX._Z._Z._Z._Z.N", "MQA", "Real effective exchange rate (consumer prices)", "index");
        OECD.define("money_growth", kei, "{c}.{f}.MABM.GR._Z.Y.GY", "MQA", "Broad money (M3) growth, on a year ago", "%");
        // houses
        OECD.define("house_prices", house, "{c}.{f}.HPI.IX", "QA", "House prices", "index");
        OECD.define("real_house_prices", house, "{c}.{f}.RHP.IX", "QA", "House prices less consumer inflation", "index");
        OECD.define("price_to_income", house, "{c}.{f}.HPI_YDH.IX", "QA", "House prices relative to income", "index");
        OECD.define("price_to_rent", house, "{c}.{f}.HPI_RPI.IX", "QA", "House prices relative to rents", "index");
        // trade and government
        OECD.define("exports", kei, "{c}.{f}.EX.GR._T.Y.GY", "MQA", "Goods exports growth, on a year ago", "%");
        OECD.define("imports", kei, "{c}.{f}.IM.GR._T.Y.GY", "MQA", "Goods imports growth, on a year ago", "%");
        OECD.define("current_account", kei, "{c}.{f}.CA_GDP.PT_B1GQ._T.Y._Z", "QA", "Current account balance", "% of GDP");
        OECD.define("output_gap", eo, "{c}.GAP.{f}", "A", "Output gap, Economic Outlook", "% of potential GDP");
        OECD.define("budget_balance", eo, "{c}.NLGQ.{f}", "A", "Government net lending, Economic Outlook", "% of GDP");
        OECD.define("public_debt", eo, "{c}.GGFLQ.{f}", "A", "Government gross debt, Economic Outlook", "% of GDP");
        OECD.define("tax_revenue", tax, "{c}.TAX_REV.S13._T._T.PT_B1GQ.{f}", "A", "Tax revenue", "% of GDP");
    }
}
