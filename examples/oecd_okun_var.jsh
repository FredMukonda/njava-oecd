// OECD data in NJava: Okun's law for four countries, then a small VAR for the United Kingdom.
// Workbench: paste it into the console. Needs internet the first time (answers are kept for a day); no key is needed.

// ===== Step 1: quarterly growth and unemployment ====================================
String[] who = {"USA", "GBR", "FRA", "JPN"};
Table q = OECD.get("USA GBR FRA JPN", "growth unemployment", "Q", "1990", "2019");      // before Covid-19

// ===== Step 2: Okun's law, change in unemployment on a year ago = a + b growth ======
double[] slope = new double[who.length];
double[] band = new double[who.length];
for (int i = 0; i < who.length; i++) {
    Table one = OECD.complete(OECD.country(q, who[i]));
    double[] u = Data.col(one, "unemployment");
    double[] g = Data.col(one, "growth");
    double[] du = new double[u.length - 4];
    double[] gg = new double[u.length - 4];
    for (int t = 4; t < u.length; t++) { du[t - 4] = u[t] - u[t - 4]; gg[t - 4] = g[t]; }
    Ols fit = Ols.fit("du " + who[i], du, new String[]{"growth"}, gg).robust();
    fit.summary();
    slope[i] = -fit.beta[1];        // how much one more point of growth cuts unemployment
    band[i] = 1.96 * fit.se[1];
}

// ===== Step 3: compare the countries ================================================
// Yearly changes overlap from quarter to quarter (see the low Durbin-Watson), so the true margins are wider than these.
for (int i = 0; i < who.length; i++)
    System.out.println(String.format("%s: one point more growth goes with %.2f points less unemployment (+/- %.2f)", who[i], slope[i], band[i]));
Plot.show(Plot.errorBars("Okun's law, 1990-2019", "points less unemployment per point of growth", who, slope, band));

// ===== Step 4: UK growth, inflation and the 3-month interest rate ===================
Table d = OECD.complete(OECD.get("GBR", "growth inflation rate=short_rate", "Q", "1992Q4", "2019Q4"));
double[] y = Data.col(d, "growth");
double[] p = Data.col(d, "inflation");
double[] r = Data.col(d, "rate");
OECD.plot(d, "rate");

// ===== Step 5: the VAR ==============================================================
String[] names = {"growth", "inflation", "rate"};
Var.select(names, 6, y, p, r);
Var v = Var.fit(names, 2, y, p, r);
v.summary();
v.grangerAll();
v.irf(12);
