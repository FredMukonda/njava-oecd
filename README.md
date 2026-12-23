# njava-oecd

**OECD data: ready-made indicators and any OECD Data Explorer dataset**, a package for [NJava](https://github.com/FredMukonda), the pure-Java econometrics platform.

It reads the OECD's free web service (sdmx.oecd.org) into tables. No key is needed.

## Install

In the NJava Workbench (or the `njava` console), type:

```java
xenoInstall("oecd");
```

## Ready-made indicators

```java
Table t = OECD.get("USA, United Kingdom, Germany", "inflation unemployment", "M", "2000", "today");
OECD.plot(t, "inflation");
Table uk = OECD.country(t, "GBR");          // one country, ready for Data.col, Ols and Var
Table w = OECD.wide(t, "inflation");        // one column per country
```

The frequency is `"M"`, `"Q"` or `"A"`. Countries are ISO codes, names separated by commas, `"members"` (the 38 OECD
members), OECD groups such as `G7` or `EA20`, or `"all"`. Rename an indicator with `rate=short_rate`.

| name | frequencies | what it is |
|---|---|---|
| `inflation` | M Q A | Consumer price inflation, on a year ago, % |
| `core_inflation` | M Q A | Inflation without food and energy, on a year ago, % |
| `food_inflation` | M Q A | Food price inflation, on a year ago, % |
| `cpi` | M Q A | Consumer price index, index |
| `growth` | Q A | Real GDP growth, on a year ago, % |
| `growth_qoq` | Q | Real GDP growth, on the quarter before, % |
| `consumption` | Q A | Household consumption growth, on a year ago, % |
| `investment` | Q A | Fixed investment growth, on a year ago, % |
| `industrial_production` | M Q A | Industrial production, seasonally adjusted, index |
| `retail_sales` | M Q A | Retail trade volume, seasonally adjusted, index |
| `cli` | M | Composite leading indicator (100 = trend), index |
| `business_confidence` | M | Business confidence (100 = average), index |
| `consumer_confidence` | M | Consumer confidence (100 = average), index |
| `unemployment` | M Q A | Unemployment rate, seasonally adjusted, % |
| `youth_unemployment` | M Q A | Unemployment rate, ages 15 to 24, % |
| `employment` | Q A | Employment rate, ages 15 to 64, % |
| `wages` | M Q A | Hourly earnings growth, manufacturing, % |
| `overnight_rate` | M Q A | Overnight interest rate, % a year |
| `short_rate` | M Q A | 3-month interest rate, % a year |
| `long_rate` | M Q A | 10-year government bond yield, % a year |
| `share_prices` | M Q A | Share prices, index |
| `reer` | M Q A | Real effective exchange rate (consumer prices), index |
| `money_growth` | M Q A | Broad money (M3) growth, on a year ago, % |
| `house_prices` | Q A | House prices, index |
| `real_house_prices` | Q A | House prices less consumer inflation, index |
| `price_to_income` | Q A | House prices relative to income, index |
| `price_to_rent` | Q A | House prices relative to rents, index |
| `exports` | M Q A | Goods exports growth, on a year ago, % |
| `imports` | M Q A | Goods imports growth, on a year ago, % |
| `current_account` | Q A | Current account balance, % of GDP |
| `output_gap` | A | Output gap, Economic Outlook, % of potential GDP |
| `budget_balance` | A | Government net lending, Economic Outlook, % of GDP |
| `public_debt` | A | Government gross debt, Economic Outlook, % of GDP |
| `tax_revenue` | A | Tax revenue, % of GDP |

Most series cover the OECD members and large economies such as South Africa, Brazil, China and India. `tax_revenue`
covers about 150 countries, Zambia included. The Economic Outlook series run a few years ahead, as projections.
`OECD.define(...)` adds an indicator of your own.

## Any other dataset

```java
OECD.search("revenue statistics africa");                      // find it
OECD.info("DF_RSAFRICA");                                      // its dimensions
OECD.codes("DF_RSAFRICA", "STANDARD_REVENUE", "value added");  // the codes of one dimension
Table z = OECD.query("DF_RSAFRICA",
    "REF_AREA=ZMB MEASURE=TAX_REV SECTOR=S13 UNIT_MEASURE=PT_B1GQ STANDARD_REVENUE=T_1000+T_5111", "2000", "");
OECD.plot(z, "value");
```

A dimension left out of the filter means all its codes. You can also choose data on data-explorer.oecd.org, press
"Developer API", copy the data query and give it to `OECD.url("...")`.

## Downloads

The OECD limits how many downloads one computer may make in an hour. Answers are kept for a day, and lists of
datasets and codes for a month, in `.njava/oecd` in your home folder, so repeating a call costs nothing.
`OECD.refresh()` empties it, `OECD.quiet(true)` stops the reports, `OECD.verbose(true)` prints the addresses.
This package is not endorsed by the OECD. When you publish results, cite the OECD dataset.

## Examples

- `oecd_basics`: indicators, charts, tax revenue in Zambia and its neighbours, any dataset
- `oecd_okun_var`: Okun's law for four countries, then a VAR for the United Kingdom

## For the author: changing the package

1. Edit the sources in `src/njava/oecd/`.
2. Build `jar/oecd.jar`: `build.bat` (Windows), or in NJava: `njava.Pkg.build("C:/.../njava-oecd")`.
3. Test without internet: `/open tests/run_tests.jsh` in the console, started from this folder.
4. Raise `Version` in `DESCRIPTION`, commit and push.
