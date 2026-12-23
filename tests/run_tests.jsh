// Offline tests of njava.oecd on saved OECD answers. In the NJava console, from this folder: /open tests/run_tests.jsh
import java.time.LocalDate;
int failed = 0;
void check(String what, boolean ok) { System.out.println((ok ? "ok      " : "FAILED  ") + what); if (!ok) failed++; }
String err(Runnable r) { try { r.run(); return ""; } catch (RuntimeException e) { return String.valueOf(e.getMessage()); } }
String prices = Files.readString(Path.of("tests/data/prices.csv")), house = Files.readString(Path.of("tests/data/house_structure.json"));
String[] asked = {""};
String flows = "{\"data\":{\"dataflows\":[{\"id\":\"DSD_AN_HOUSE_PRICES@DF_HOUSE_PRICES\",\"agencyID\":\"OECD.ECO.MPD\",\"version\":\"1.0\",\"name\":\"House prices\"},{\"id\":\"A@DF_X\",\"agencyID\":\"P\",\"version\":\"1.0\",\"name\":\"X\"},{\"id\":\"B@DF_X\",\"agencyID\":\"P\",\"version\":\"1.0\",\"name\":\"X\"}]}}";
OECD.downloader(u -> { asked[0] = u; return u.contains("/dataflow/all/") ? flows : u.contains("/dataflow/") ? house : u.contains("ZMB") ? "" : prices; });
OECD.quiet(true);
Table g = OECD.get("USA, United Kingdom", "infl=inflation", "M", "2025", "today");
check("get: rows and columns", g.rowCount() > 3 && g.columnNames().equals(List.of("country", "iso3", "period", "date", "time", "infl")));
check("get: a value from the file", Math.abs(OECD.between(OECD.country(g, "USA"), "2025-07", "2025-07").doubleColumn("infl").getDouble(0) - 2.704902) < 1e-9);
check("get: the key and dates", asked[0].contains("/USA+GBR.M.N.CPI.PA._T.N.GY?") && asked[0].contains("startPeriod=2025&") && !asked[0].contains("endPeriod"));
Table w = OECD.wide(g, "infl");
check("wide: one column per country, dates in order", w.containsColumn("GBR") && w.containsColumn("USA") && w.dateColumn("date").get(0).isBefore(w.dateColumn("date").get(1)));
Table q = OECD.query("DF_HOUSE_PRICES", "MEASURE=RHP REF_AREA=USA+GBR", "2000Q1", "2010Q4");
check("query: named codes in the dataset's order", asked[0].contains("DF_HOUSE_PRICES,1.0/USA+GBR..RHP.?") && asked[0].contains("startPeriod=2000-Q1&endPeriod=2010-Q4"));
check("query: columns", q.containsColumn("EXPENDITURE") && q.containsColumn("value") && !q.containsColumn("STRUCTURE"));
check("query: wrong code explained", err(() -> OECD.query("DF_HOUSE_PRICES", "MEASURE=ZZZ")).contains("has no code ZZZ"));
check("query: wrong dimension explained", err(() -> OECD.query("DF_HOUSE_PRICES", "COUNTRY=USA")).contains("REF_AREA"));
check("query: name shared by two datasets", err(() -> OECD.query("DF_X", "")).contains("P,A@DF_X,1.0"));
check("codeTable", OECD.codeTable("DF_HOUSE_PRICES", "measure").rowCount() == 7);
OECD.url("https://sdmx.oecd.org/public/rest/data/OECD.SDD.TPS,DSD_PRICES@DF_PRICES_ALL,1.0/USA+GBR.M.N.CPI.PA._T.N.GY?startPeriod=2025-01&dimensionAtObservation=AllDimensions");
check("url: key kept", asked[0].contains("DF_PRICES_ALL,1.0/USA+GBR.M.N.CPI.PA._T.N.GY?") && asked[0].contains("startPeriod=2025-01"));
check("no data explained", err(() -> OECD.get("ZMB", "inflation", "M")).contains("WDI"));
check("wrong indicator explained", err(() -> OECD.get("USA", "inflatoin", "M")).contains("OECD.indicators()"));
check("wrong frequency explained", err(() -> OECD.get("USA", "growth", "M")).contains("Q or A"));
check("wrong country explained", err(() -> OECD.get("Narnia", "inflation", "M")).contains("Unknown country"));
check("dates", OECD.periodDate("2020-Q3").toString().equals("2020-07-01") && OECD.periodDate("2020-S2").toString().equals("2020-07-01") && OECD.periodDate("2020-W01").toString().equals("2019-12-30") && OECD.decYear(OECD.periodDate("2000-04")) == 2000.25);
check("between counts a year to its end", OECD.between(g, "", "2025").rowCount() == g.where(g.dateColumn("date").isBefore(LocalDate.of(2026, 1, 1))).rowCount());
OECD.downloader(null); OECD.quiet(false);
System.out.println(failed == 0 ? "All tests passed." : failed + " failed.");
