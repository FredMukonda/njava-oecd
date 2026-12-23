// OECD data in NJava (package njava.oecd): first steps.
// Workbench: paste it into the console. Needs internet the first time (answers are kept for a day); no key is needed.

// ===== Step 1: the ready-made indicators ============================================
OECD.indicators();

// ===== Step 2: inflation and unemployment, monthly ==================================
Table m = OECD.get("USA, United Kingdom, Germany", "inflation unemployment", "M", "2000", "today");
OECD.plot(m, "inflation");
OECD.plot(m, "unemployment");

// ===== Step 3: one country, and one column per country ==============================
Table uk = OECD.country(m, "GBR");
Table wide = OECD.wide(m, "inflation");
double[] ukInflation = Data.col(OECD.complete(uk), "inflation");
Stats.describe(new String[]{"UK inflation"}, ukInflation);

// ===== Step 4: tax revenue in Zambia and its neighbours =============================
// Most OECD data cover its members and large economies; the tax data cover about 150 countries, Zambia included.
Table tax = OECD.get("Zambia, Malawi, Botswana, Namibia, South Africa", "tax_revenue", "A", "2000", "");
OECD.plot(tax, "tax_revenue");

// ===== Step 5: any other OECD dataset ===============================================
OECD.search("revenue statistics africa");                    // find it
OECD.info("DF_RSAFRICA");                                    // its dimensions
OECD.codes("DF_RSAFRICA", "STANDARD_REVENUE", "value added");     // codes of one dimension that mention some words
String pick = "REF_AREA=ZMB MEASURE=TAX_REV SECTOR=S13 UNIT_MEASURE=PT_B1GQ STANDARD_REVENUE=T_1000+T_5111";
Table z = OECD.query("DF_RSAFRICA", pick, "2000", "");       // income taxes and VAT in Zambia, % of GDP
OECD.plot(z, "value");
Table zw = OECD.wide(z, "STANDARD_REVENUE");                 // one column per tax

// ===== Step 6: save to CSV ==========================================================
OECD.writeCsv(tax, "output/oecd_tax.csv");
