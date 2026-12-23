package njava.oecd;

import njava.Out;
import njava.Plot;
import org.knowm.xchart.XYChart;
import org.knowm.xchart.style.Styler;
import tech.tablesaw.api.DateColumn;
import tech.tablesaw.api.DoubleColumn;
import tech.tablesaw.api.StringColumn;
import tech.tablesaw.api.Table;
import tech.tablesaw.columns.Column;

import java.awt.Color;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.*;
import java.util.function.Function;

/**
 * OECD data, read straight from the OECD Data Explorer's web service (sdmx.oecd.org, free, no key) into tables.
 * <pre>
 *   Table t = OECD.get("USA GBR DEU", "inflation unemployment", "M", "2000", "today");   // ready-made indicators
 *   OECD.plot(t, "inflation");                    // one line per country
 *   OECD.indicators();                            // the ready-made indicators
 *
 *   OECD.search("house prices");                  // find any of the OECD's datasets
 *   OECD.info("DF_HOUSE_PRICES");                 // its dimensions
 *   OECD.codes("DF_HOUSE_PRICES", "MEASURE");     // the codes of one dimension
 *   Table h = OECD.query("DF_HOUSE_PRICES", "REF_AREA=USA+GBR FREQ=Q MEASURE=RHP", "2000", "");
 *   Table w = OECD.wide(h, "REF_AREA");           // one column per country
 * </pre>
 * Countries are ISO codes (GBR or GB), names separated by commas ("United Kingdom, Japan"), OECD group codes
 * (OECD, G7, EA20 ...), "members" (the 38 OECD members) or "all". Dates are "2000", "2000Q1", "2000-01", "today" or "".
 * <p>
 * The OECD limits how many downloads one computer may make in an hour, so answers are kept for a day (lists of datasets
 * and codes for a month) in ~/.njava/oecd; {@link #refresh()} empties it. This package is not endorsed by the OECD.
 */
public final class OECD {
    private OECD() {}

    private static final String BASE = "https://sdmx.oecd.org/public/rest/";
    private static final Duration DATA_AGE = Duration.ofDays(1), LIST_AGE = Duration.ofDays(30);
    private static final String CSV = "application/vnd.sdmx.data+csv; charset=utf-8; labels=both",
            JSON = "application/vnd.sdmx.structure+json; charset=utf-8; version=1.0";
    private static final String UA = "Mozilla/5.0 (compatible; NJava-OECD/1.0)";

    /** The ISO codes of the 38 OECD members ("members" in {@link #get}). */
    public static final List<String> MEMBERS = List.of("AUS", "AUT", "BEL", "CAN", "CHL", "COL", "CRI", "CZE", "DNK", "EST", "FIN", "FRA",
            "DEU", "GRC", "HUN", "ISL", "IRL", "ISR", "ITA", "JPN", "KOR", "LVA", "LTU", "LUX", "MEX", "NLD", "NZL", "NOR", "POL", "PRT",
            "SVK", "SVN", "ESP", "SWE", "CHE", "TUR", "GBR", "USA");

    private static boolean quiet = false, verbose = false, lastStale = false;
    private static HttpClient http;
    private static Function<String, String> downloader = null;
    private static List<Flow> flowList;
    private static final Map<String, Structure> STRUCTURES = new HashMap<>();
    private static final Map<String, String> LABELS = new HashMap<>();            // "DIMENSION\0CODE" -> label, learned from the data
    private static final Map<String, String> TITLES = new HashMap<>();            // column -> chart title

    // ------------------------------------------------------------------ settings

    /** Turns the reports printed by get and query off (true) or back on (false, the default). */
    public static void quiet(boolean q) { quiet = q; }

    /** true prints every address that is downloaded. */
    public static void verbose(boolean v) { verbose = v; }

    /** The folder where downloaded answers are kept. */
    public static Path cacheDir() { return Path.of(System.getProperty("user.home"), ".njava", "oecd"); }

    /** Empties the cache, so the next calls fetch fresh data. */
    public static void refresh() {
        try (var s = Files.list(cacheDir())) {
            s.forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) { } });
        } catch (IOException ignored) { }
        flowList = null; STRUCTURES.clear();
        if (!quiet) System.out.println("OECD cache emptied: " + cacheDir());
    }

    /** Replaces the downloader (address to text) by your own function, e.g. saved answers for tests; null goes back to the internet. */
    public static void downloader(Function<String, String> f) { downloader = f; flowList = null; STRUCTURES.clear(); }

    // ------------------------------------------------------------------ ready-made indicators

    private record Indicator(String name, String flow, String key, String freqs, String description, String unit) {}
    private static final Map<String, Indicator> INDICATORS = new LinkedHashMap<>();

    /**
     * Adds a ready-made indicator of your own for {@link #get}. key is the OECD key of the dataset with {c} where the
     * countries go and {f} where the frequency goes; frequencies lists the ones it has, e.g. "MQA".
     */
    public static void define(String name, String dataset, String key, String frequencies, String description, String unit) {
        if (!key.contains("{c}")) throw new IllegalArgumentException("The key needs {c} where the countries go, e.g. \"{c}.{f}.N.CPI.PA._T.N.GY\".");
        INDICATORS.put(name.toLowerCase(Locale.ROOT), new Indicator(name.toLowerCase(Locale.ROOT), dataset, key,
                frequencies.toUpperCase(Locale.ROOT), description, unit));
    }

    static { Indicators.register(); }

    /** Prints the ready-made indicators that {@link #get} knows by name. */
    public static void indicators() {
        String[][] r = new String[INDICATORS.size()][];
        int i = 0;
        for (Indicator x : INDICATORS.values()) r[i++] = new String[]{x.name, String.join(" ", x.freqs.split("")), x.description + ", " + x.unit};
        StringBuilder o = new StringBuilder(Out.title("OECD ready-made indicators")).append('\n');
        o.append(Out.block(new String[]{"name", "freq", "what it is"}, r, new boolean[3], 1));
        o.append(Out.reading("Use them in OECD.get(\"USA GBR\", \"inflation unemployment\", \"M\", \"2000\", \"today\"). "
                + "Anything else: OECD.search(\"words\") and OECD.query.")).append('\n').append(Out.end());
        Out.print(o);
    }

    /** The ready-made indicators as a table: name, freq, description, unit, dataset, key. */
    public static Table indicatorTable() {
        StringColumn[] c = cols("name", "freq", "description", "unit", "dataset", "key");
        for (Indicator x : INDICATORS.values()) {
            String[] v = {x.name, x.freqs, x.description, x.unit, x.flow, x.key};
            for (int j = 0; j < v.length; j++) c[j].append(v[j]);
        }
        return Table.create("OECD indicators", c);
    }

    /** Ready-made indicators for some countries, the whole history. */
    public static Table get(String countries, String indicators, String frequency) { return get(countries, indicators, frequency, "", ""); }

    /**
     * Ready-made indicators for some countries as one long table: country, iso3, period, date, time (decimal year), then one
     * column per indicator. frequency is "M", "Q" or "A". Indicators can be renamed: "infl=inflation u=unemployment".
     * The table suits Data.col, Ols and Var after {@link #country}, and panels after {@link #complete}.
     */
    public static Table get(String countries, String indicators, String frequency, String start, String end) {
        String f = frequency == null || frequency.isBlank() ? "" : frequency.strip().substring(0, 1).toUpperCase(Locale.ROOT);
        if (!f.matches("[MQA]")) throw new IllegalArgumentException("frequency must be \"M\" (monthly), \"Q\" (quarterly) or \"A\" (annual).");
        List<String[]> spec = new ArrayList<>();
        for (String p : (indicators == null ? "" : indicators).strip().split("[\\s,;]+")) {
            if (p.isEmpty()) continue;
            int eq = p.indexOf('=');
            spec.add(new String[]{eq < 0 ? p : p.substring(0, eq), (eq < 0 ? p : p.substring(eq + 1)).toLowerCase(Locale.ROOT)});
        }
        if (spec.isEmpty()) throw new IllegalArgumentException("Name at least one indicator, e.g. \"inflation\". OECD.indicators() lists them.");
        for (String[] s : spec) {
            Indicator x = INDICATORS.get(s[1]);
            if (x == null) throw new IllegalArgumentException("No ready-made indicator called \"" + s[1] + "\". OECD.indicators() lists them; "
                    + "OECD.search(\"words\") finds any other OECD dataset for OECD.query.");
            if (!x.freqs.contains(f)) throw new IllegalArgumentException("The OECD has \"" + x.name + "\" at frequency "
                    + String.join(" or ", x.freqs.split("")) + ", not " + f + ".");
        }
        String cc = countryKey(countries);
        List<String> asked = cc.isEmpty() ? List.of() : List.of(cc.split("\\+"));

        TreeMap<String, Object[]> rows = new TreeMap<>();
        boolean stale = false;
        List<String> notes = new ArrayList<>();
        int n = spec.size();
        for (int k = 0; k < n; k++) {
            Indicator x = INDICATORS.get(spec.get(k)[1]);
            Csv d = fetchData(x.flow, x.key.replace("{c}", cc).replace("{f}", f), start, end);
            if (d == null) { notes.add("The OECD has no " + x.name + " for these countries and dates (column left NaN)."); continue; }
            stale |= lastStale;
            int area = d.col("REF_AREA"), per = d.col("TIME_PERIOD"), val = d.col("OBS_VALUE");
            Set<String> have = new HashSet<>();
            int twice = 0;
            for (String[] r : d.rows) {
                double v = number(r[val]);
                if (Double.isNaN(v)) continue;
                String iso = r[area];
                have.add(iso);
                String label = countryName(iso, d.label(r, area));
                Object[] row = rows.computeIfAbsent(label + "\0" + iso + "\0" + r[per], z -> {
                    Object[] a = new Object[3 + n]; Arrays.fill(a, 3, 3 + n, Double.NaN); return a; });
                row[0] = label; row[1] = iso; row[2] = r[per];
                if (!Double.isNaN((Double) row[3 + k])) twice++; else row[3 + k] = v;
            }
            if (twice > 0) notes.add(x.name + ": the OECD sent more than one series per country; the first was kept.");
            List<String> miss = new ArrayList<>(asked);
            miss.removeAll(have);
            if (!miss.isEmpty() && !have.isEmpty()) notes.add("No " + x.name + " for: " + String.join(", ", miss) + ".");
            TITLES.put(spec.get(k)[0], x.description + (x.unit.isEmpty() ? "" : " (" + x.unit + ")"));
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("The OECD has no such data for " + countries + " at these dates. "
                + "It covers its members and some partner countries; for other countries try WDI (xenoInstall(\"wdi\")).");
        StringColumn[] s = cols("country", "iso3", "period");
        DateColumn dc = DateColumn.create("date");
        DoubleColumn tc = DoubleColumn.create("time");
        DoubleColumn[] v = new DoubleColumn[n];
        for (int k = 0; k < n; k++) v[k] = DoubleColumn.create(spec.get(k)[0]);
        for (Object[] r : rows.values()) {
            for (int j = 0; j < 3; j++) s[j].append((String) r[j]);
            LocalDate d = periodDate((String) r[2]);
            dc.append(d); tc.append(decYear(d));
            for (int k = 0; k < n; k++) v[k].append((Double) r[3 + k]);
        }
        Table t = Table.create("OECD", s);
        t.addColumns(dc, tc);
        t.addColumns(v);
        if (!quiet) Out.print(getReport(t, spec, f, notes, stale));
        return t;
    }

    private static String getReport(Table t, List<String[]> spec, String f, List<String> notes, boolean stale) {
        LinkedHashSet<String> names = new LinkedHashSet<>(t.stringColumn("country").asList());
        StringBuilder o = new StringBuilder(Out.title("OECD data")).append('\n');
        o.append(Out.kv("countries", names.size() <= 6 ? String.join(", ", names) : names.size() + " countries and groups")).append('\n');
        o.append(Out.kv("frequency", f.equals("M") ? "monthly" : f.equals("Q") ? "quarterly" : "annual", "rows", String.valueOf(t.rowCount()))).append('\n');
        o.append(Out.kv("source", "OECD Data Explorer (sdmx.oecd.org)")).append('\n').append(Out.section("Indicators")).append('\n');
        String[][] r = new String[spec.size()][];
        for (int k = 0; k < r.length; k++) {
            String c = spec.get(k)[0];
            Indicator x = INDICATORS.get(spec.get(k)[1]);
            int obs = 0; String a = null, b = null;
            for (int i = 0; i < t.rowCount(); i++) if (!Double.isNaN(t.doubleColumn(c).getDouble(i))) {
                String p = t.stringColumn("period").get(i); obs++;
                if (a == null || p.compareTo(a) < 0) a = p;
                if (b == null || p.compareTo(b) > 0) b = p;
            }
            r[k] = new String[]{c, cut(x.description, 40), x.unit, String.valueOf(obs), a == null ? "-" : a + " to " + b};
        }
        o.append(Out.block(new String[]{"column", "description", "unit", "obs", "periods"}, r, new boolean[]{false, false, false, true, false}, 1));
        if (t.dateColumn("date").max().isAfter(LocalDate.now())) o.append(Out.reading("Periods after today are OECD Economic Outlook projections. OECD.between(t, \"\", \""
                + (LocalDate.now().getYear() - 1) + "\") leaves them out.")).append('\n');
        for (String s : notes) o.append(Out.reading(s)).append('\n');
        if (stale) o.append(staleNote());
        return o.append(Out.end()).toString();
    }

    // ------------------------------------------------------------------ any dataset

    /** Everything a dataset has for a filter, all dates; see {@link #query(String, String, String, String)}. */
    public static Table query(String dataset, String filter) { return query(dataset, filter, "", ""); }

    /**
     * Any OECD dataset. dataset is a code from {@link #search}, such as "DF_PRICES_ALL", or the full
     * "OECD.SDD.TPS,DSD_PRICES@DF_PRICES_ALL". filter names codes by dimension, "REF_AREA=USA+GBR FREQ=M MEASURE=CPI"
     * (a dimension left out means all its codes), or is an OECD key such as "USA+GBR.M.N.CPI.PA._T.N.GY".
     * The table has one column per dimension, then period, date, time (decimal year) and value.
     */
    public static Table query(String dataset, String filter, String start, String end) {
        String flow = flowRef(dataset);
        String key = filter == null || filter.isBlank() || filter.strip().equalsIgnoreCase("all") ? "all"
                : filter.contains("=") ? keyFrom(flow, filter) : filter.strip();
        return dataTable(fetchData(flow, key, start, end), flow, key);
    }

    /**
     * The data behind an address copied from the OECD Data Explorer (data-explorer.oecd.org: choose the data, then
     * "Developer API", and copy the data query). Same table as {@link #query(String, String, String, String)}.
     */
    public static Table url(String address) {
        String a = address.strip();
        int i = a.indexOf("/rest/data/");
        if (!a.startsWith("https://sdmx.oecd.org/") || i < 0) throw new IllegalArgumentException("Give the data query that the OECD Data Explorer "
                + "shows under \"Developer API\"; it starts with https://sdmx.oecd.org/public/rest/data/");
        String[] q = a.substring(i + 11).split("\\?", 2);
        int slash = q[0].indexOf('/');
        String flow = java.net.URLDecoder.decode(slash < 0 ? q[0] : q[0].substring(0, slash), StandardCharsets.UTF_8);
        String key = slash < 0 ? "all" : java.net.URLDecoder.decode(q[0].substring(slash + 1).replace("+", "%2B"), StandardCharsets.UTF_8).replaceAll("/.*$", "");
        String from = "", to = "", last = "";
        if (q.length > 1) for (String p : q[1].split("&")) {
            if (p.startsWith("startPeriod=")) from = p.substring(12);
            if (p.startsWith("endPeriod=")) to = p.substring(10);
            if (p.startsWith("lastNObservations=")) last = p.substring(18);
        }
        return dataTable(fetchData(flow, key.isEmpty() ? "all" : key, from, to, last), flow, key);
    }

    private static Table dataTable(Csv d, String flow, String key) {
        if (d == null) throw new IllegalArgumentException("The OECD has no data for this selection (" + flow + ", key " + key
                + "). Leave a dimension out to see which codes exist, or look with OECD.codes(\"" + shortId(flow) + "\", \"DIMENSION\").");
        int per = d.col("TIME_PERIOD"), val = d.col("OBS_VALUE");
        List<Integer> dims = d.dimensions();
        StringColumn[] sc = new StringColumn[dims.size()];
        List<String> fixed = new ArrayList<>(), vary = new ArrayList<>();
        for (int j = 0; j < sc.length; j++) {
            int c = dims.get(j);
            sc[j] = StringColumn.create(d.head[c]);
            Set<String> seen = new LinkedHashSet<>();
            for (String[] r : d.rows) { sc[j].append(r[c]); if (seen.add(r[c])) LABELS.put(d.head[c] + "\0" + r[c], d.label(r, c)); }
            if (seen.size() == 1) fixed.add(d.head[c]); else vary.add(d.head[c]);
        }
        StringColumn pc = StringColumn.create("period");
        DateColumn dc = DateColumn.create("date");
        DoubleColumn tc = DoubleColumn.create("time"), vc = DoubleColumn.create("value");
        for (String[] r : d.rows) {
            LocalDate x = periodDate(r[per]);
            pc.append(r[per]); dc.append(x); tc.append(decYear(x)); vc.append(number(r[val]));
        }
        Table t = Table.create(shortId(flow), sc);
        t.addColumns(pc, dc, tc, vc);
        List<String> order = new ArrayList<>(vary);
        order.add("date");
        t = t.sortAscendingOn(order.toArray(new String[0]));
        t.setName(shortId(flow));
        if (!d.title.isEmpty()) TITLES.put(t.name(), d.title);
        if (!quiet) Out.print(queryReport(t, d, flow, fixed, vary));
        return t;
    }

    private static String queryReport(Table t, Csv d, String flow, List<String> fixed, List<String> vary) {
        StringBuilder o = new StringBuilder(Out.title("OECD " + shortId(flow))).append('\n');
        if (!d.title.isEmpty()) o.append(Out.kv("dataset", d.title)).append('\n');
        o.append(Out.kv("rows", String.valueOf(t.rowCount()), "periods", minMax(t.stringColumn("period")))).append('\n');
        if (!vary.isEmpty()) {
            o.append(Out.section("Dimensions with several codes")).append('\n');
            String[][] r = new String[vary.size()][];
            for (int i = 0; i < r.length; i++) {
                List<String> u = new ArrayList<>(new LinkedHashSet<>(t.stringColumn(vary.get(i)).asList()));
                r[i] = new String[]{vary.get(i), String.valueOf(u.size()), cut(String.join(" ", u), 46)};
            }
            o.append(Out.block(new String[]{"dimension", "codes", "which"}, r, new boolean[]{false, true, false}, 1));
        }
        if (!fixed.isEmpty() && t.rowCount() > 0) {
            o.append(Out.section("The same in every row")).append('\n');
            String[][] r = new String[fixed.size()][];
            for (int i = 0; i < r.length; i++) {
                String c = t.stringColumn(fixed.get(i)).get(0);
                r[i] = new String[]{fixed.get(i), c, cut(LABELS.getOrDefault(fixed.get(i) + "\0" + c, ""), 44)};
            }
            o.append(Out.block(new String[]{"dimension", "code", "meaning"}, r, new boolean[3], 1));
        }
        if (vary.size() == 1) o.append(Out.reading("OECD.wide(t, \"" + vary.get(0) + "\") gives one column per code; OECD.plot(t, \"value\") draws them.")).append('\n');
        else if (vary.size() > 1) o.append(Out.reading("Several dimensions vary. Name codes for all but one of them to get one series per code.")).append('\n');
        if (lastStale) o.append(staleNote());
        return o.append(Out.end()).toString();
    }

    /** What a code means, for codes seen in downloaded data, e.g. OECD.label("REF_AREA", "GBR"); the code itself when unknown. */
    public static String label(String dimension, String code) {
        String l = LABELS.getOrDefault(dimension + "\0" + code, "");
        return l.isEmpty() ? code : l;
    }

    // ------------------------------------------------------------------ finding datasets and codes

    private record Flow(String agency, String id, String version, String name) {
        String ref() { return agency + "," + id + "," + version; }
        String shortName() { return id.substring(id.indexOf('@') + 1); }
    }
    private record Dim(String id, String name, Map<String, String> codes) {}
    private record Structure(String title, List<Dim> dims) {}

    /** Every OECD dataset as a table: dataset, name, agency, id, version. */
    public static Table datasets() {
        StringColumn[] c = cols("dataset", "name", "agency", "id", "version");
        for (Flow f : flows()) { c[0].append(f.shortName()); c[1].append(f.name); c[2].append(f.agency); c[3].append(f.id); c[4].append(f.version); }
        return Table.create("OECD datasets", c);
    }

    /** Prints the datasets whose code or name has every word, e.g. OECD.search("house prices"). */
    public static void search(String words) {
        String[] ws = words.toLowerCase(Locale.ROOT).strip().split("\\s+");
        List<Flow> hit = new ArrayList<>();
        for (Flow f : flows()) {
            String hay = (f.id + " " + f.name).toLowerCase(Locale.ROOT);
            boolean ok = true;
            for (String w : ws) ok &= hay.contains(w);
            if (ok) hit.add(f);
        }
        hit.sort(Comparator.comparingInt((Flow f) -> (Arrays.stream(ws).allMatch(f.name.toLowerCase(Locale.ROOT)::contains) ? 0 : 1000) + f.name.length()));
        StringBuilder o = new StringBuilder(Out.title("OECD datasets matching \"" + words.strip() + "\"")).append('\n');
        int show = Math.min(hit.size(), 40);
        if (show == 0) o.append(Out.reading("Nothing found. Try fewer or shorter words, e.g. \"price\".")).append('\n');
        else {
            String[][] r = new String[show][];
            for (int i = 0; i < show; i++) r[i] = new String[]{hit.get(i).shortName(), cut(hit.get(i).name, 60)};
            o.append(Out.block(new String[]{"dataset", "name"}, r, new boolean[2], 1));
            o.append(Out.reading((hit.size() > show ? "Showing " + show + " of " + hit.size() + ". Add words to narrow it. " : "")
                    + "OECD.info(\"" + hit.get(0).shortName() + "\") shows a dataset's dimensions.")).append('\n');
        }
        Out.print(o.append(Out.end()));
    }

    /** Prints a dataset's dimensions, in the order of its key, with some of their codes. */
    public static void info(String dataset) {
        String flow = flowRef(dataset);
        Structure s = structure(flow);
        StringBuilder o = new StringBuilder(Out.title("OECD " + shortId(flow))).append('\n');
        o.append(Out.kv("dataset", s.title)).append('\n').append(Out.kv("full code", flow)).append('\n');
        o.append(Out.section("Dimensions")).append('\n');
        String[][] r = new String[s.dims.size()][];
        for (int i = 0; i < r.length; i++) {
            Dim d = s.dims.get(i);
            r[i] = new String[]{d.id, cut(d.name, 24), String.valueOf(d.codes.size()), cut(String.join(" ", d.codes.keySet()), 32)};
        }
        o.append(Out.block(new String[]{"dimension", "name", "codes", "such as"}, r, new boolean[]{false, false, true, false}, 1));
        o.append(Out.reading("OECD.codes(\"" + shortId(flow) + "\", \"" + (r.length == 0 ? "" : s.dims.get(Math.min(2, r.length - 1)).id)
                + "\") explains the codes of one dimension.")).append('\n');
        Out.print(o.append(Out.end()));
    }

    /** Prints the codes of one dimension of a dataset and what they mean. */
    public static void codes(String dataset, String dimension) { codes(dataset, dimension, ""); }

    /** Prints the codes of one dimension whose code or meaning has the text, e.g. OECD.codes("DF_PRICES_ALL", "EXPENDITURE", "food"). */
    public static void codes(String dataset, String dimension, String text) {
        Table t = codeTable(dataset, dimension);
        String q = text.strip().toLowerCase(Locale.ROOT);
        List<String[]> r = new ArrayList<>();
        for (int i = 0; i < t.rowCount(); i++) {
            String c = t.stringColumn("code").get(i), m = t.stringColumn("meaning").get(i);
            if ((c + " " + m).toLowerCase(Locale.ROOT).contains(q)) r.add(new String[]{c, cut(m, 60)});
        }
        int show = Math.min(80, r.size());
        StringBuilder o = new StringBuilder(Out.title("OECD " + t.name())).append('\n');
        if (show > 0) o.append(Out.block(new String[]{"code", "meaning"}, r.subList(0, show).toArray(new String[0][]), new boolean[2], 1));
        o.append(Out.reading(show == 0 ? "No code matches." : show < r.size() ? "Showing " + show + " of " + r.size()
                + ". Add a word as third argument to narrow it; OECD.codeTable gives them all." : show + (show == 1 ? " code." : " codes."))).append('\n');
        Out.print(o.append(Out.end()));
    }

    /** The codes of one dimension as a table: code, meaning. */
    public static Table codeTable(String dataset, String dimension) {
        String flow = flowRef(dataset);
        Dim d = dim(structure(flow), dimension, flow);
        StringColumn[] c = cols("code", "meaning");
        d.codes.forEach((k, v) -> { c[0].append(k); c[1].append(v); });
        return Table.create(shortId(flow) + " " + d.id, c);
    }

    private static Dim dim(Structure s, String name, String flow) {
        List<String> ids = new ArrayList<>();
        for (Dim d : s.dims) { if (d.id.equalsIgnoreCase(name.strip())) return d; ids.add(d.id); }
        throw new IllegalArgumentException(shortId(flow) + " has no dimension " + name.strip() + ". Its dimensions: " + String.join(", ", ids) + ".");
    }

    private static String keyFrom(String flow, String filter) {
        Structure s = structure(flow);
        Map<String, String> want = new HashMap<>();
        for (String p : filter.strip().split("[\\s;]+")) {
            int eq = p.indexOf('=');
            if (eq < 1) throw new IllegalArgumentException("Write the filter as DIMENSION=CODE pairs separated by spaces, e.g. \"REF_AREA=USA+GBR FREQ=M\" (\"" + p + "\" is not one).");
            Dim d = dim(s, p.substring(0, eq), flow);
            String v = p.substring(eq + 1).replace(',', '+');
            if (!d.codes.isEmpty()) for (String c : v.split("\\+"))
                if (!c.isEmpty() && !d.codes.containsKey(c)) throw new IllegalArgumentException(d.id + " has no code " + c
                        + " in this dataset. OECD.codes(\"" + shortId(flow) + "\", \"" + d.id + "\") lists them.");
            want.put(d.id, v);
        }
        StringJoiner k = new StringJoiner(".");
        for (Dim d : s.dims) k.add(want.getOrDefault(d.id, ""));
        return k.toString();
    }

    private static List<Flow> flows() {
        if (flowList != null) return flowList;
        List<Flow> out = new ArrayList<>();
        for (Object o : list(map(map(Json.parse(fetch(BASE + "dataflow/all/all/latest", JSON, LIST_AGE))).get("data")).get("dataflows"))) {
            Map<String, Object> m = map(o);
            if (Boolean.TRUE.equals(m.get("isExternalReference"))) continue;       // only in the OECD's archive: no data here
            out.add(new Flow(str(m.get("agencyID")), str(m.get("id")), str(m.get("version")), name(m)));
        }
        return flowList = out;
    }

    private static String flowRef(String dataset) {
        String d = dataset.strip();
        if (d.contains(",") || d.contains("/")) return d.replace('/', ',');
        List<Flow> hit = new ArrayList<>();
        for (Flow f : flows()) if (f.id.equalsIgnoreCase(d) || f.shortName().equalsIgnoreCase(d)) hit.add(f);
        if (hit.isEmpty()) throw new IllegalArgumentException("No OECD dataset called " + d + ". Find it with OECD.search(\"words\").");
        if (hit.size() > 1) {
            StringJoiner j = new StringJoiner("\n  ");
            for (Flow f : hit) j.add(f.ref() + "   " + f.name);
            throw new IllegalArgumentException("Several OECD datasets are called " + d + ". Use the full code of one:\n  " + j);
        }
        return hit.get(0).ref();
    }

    private static Structure structure(String flow) {
        Structure had = STRUCTURES.get(flow);
        if (had != null) return had;
        String[] p = flow.split(",");
        if (p.length < 2) throw new IllegalArgumentException("Write the dataset as agency,code e.g. \"OECD.SDD.TPS,DSD_PRICES@DF_PRICES_ALL\".");
        String ver = p.length > 2 && !p[2].isBlank() ? p[2] : "latest";
        Map<String, Object> data = map(map(Json.parse(fetch(BASE + "dataflow/" + p[0] + "/" + p[1] + "/" + ver
                + "?references=all&detail=referencepartial", JSON, LIST_AGE))).get("data"));
        String title = p[1];
        for (Object o : list(data.get("dataflows"))) if (str(map(o).get("id")).equals(p[1])) title = name(map(o));
        Map<String, Map<String, String>> lists = new HashMap<>();
        for (Object o : list(data.get("codelists"))) {
            Map<String, String> codes = new LinkedHashMap<>();
            for (Object c : list(map(o).get("codes"))) codes.put(str(map(c).get("id")), name(map(c)));
            lists.put(str(map(o).get("agencyID")) + ":" + str(map(o).get("id")), codes);
        }
        Map<String, String> concepts = new HashMap<>();
        for (Object o : list(data.get("conceptSchemes"))) for (Object c : list(map(o).get("concepts"))) concepts.put(str(map(c).get("id")), name(map(c)));
        List<Dim> dims = new ArrayList<>();
        if (list(data.get("dataStructures")).isEmpty()) throw new IllegalArgumentException("The OECD has moved " + p[1] + " to its archive, so it cannot be read here.");
        Map<String, Object> dsd = map(list(data.get("dataStructures")).get(0));
        List<Object> dl = new ArrayList<>(list(map(map(dsd.get("dataStructureComponents")).get("dimensionList")).get("dimensions")));
        dl.sort(Comparator.comparingDouble(x -> map(x).get("position") instanceof Double v ? v : 0));
        Map<String, Set<String>> used = usedCodes(data);
        for (Object o : dl) {
            String id = str(map(o).get("id"));
            if (id.equals("TIME_PERIOD")) continue;
            Object rep = map(o).get("localRepresentation");
            String en = rep == null ? "" : str(map(rep).get("enumeration"));      // urn:...Codelist=AGENCY:CL_X(1.0)
            String ref = en.replaceAll("^.*=", "").replaceAll("\\(.*$", "");
            Map<String, String> all = lists.getOrDefault(ref, Map.of()), keep = new LinkedHashMap<>();
            Set<String> u = used.get(id);
            all.forEach((k, v) -> { if (u == null || u.contains(k)) keep.put(k, v); });
            dims.add(new Dim(id, concepts.getOrDefault(id, id), keep));
        }
        Structure s = new Structure(title, dims);
        STRUCTURES.put(flow, s);
        return s;
    }

    /** The codes that really have data, from the dataset's "Actual" content constraint when the OECD sends one. */
    private static Map<String, Set<String>> usedCodes(Map<String, Object> data) {
        Map<String, Set<String>> out = new HashMap<>();
        for (Object o : list(data.get("contentConstraints"))) {
            if (!str(map(o).get("type")).equalsIgnoreCase("Actual")) continue;
            for (Object r : list(map(o).get("cubeRegions"))) for (Object kv : list(map(r).get("keyValues"))) {
                Set<String> s = out.computeIfAbsent(str(map(kv).get("id")), z -> new HashSet<>());
                for (Object v : list(map(kv).get("values"))) s.add(str(v));
            }
        }
        out.values().removeIf(Set::isEmpty);
        return out;
    }

    // ------------------------------------------------------------------ working with the tables

    /** The rows of one country (ISO code or name) of a table from {@link #get} or {@link #query(String, String, String, String)}. */
    public static Table country(Table t, String country) {
        String c = countryKey(country);
        StringColumn iso = t.stringColumn(t.containsColumn("iso3") ? "iso3" : "REF_AREA");
        Table out = t.where(iso.isEqualTo(c));
        if (out.rowCount() == 0) throw new IllegalArgumentException("No rows for " + country + " in this table. It has: "
                + String.join(", ", new LinkedHashSet<>(iso.asList())) + ".");
        return out;
    }

    /**
     * One column per code, on the union of the dates: columns period, date, time, then the codes. For a table from
     * {@link #get}, column is an indicator and there is one column per country; for a table from query, column is
     * the dimension to spread, e.g. "REF_AREA".
     */
    public static Table wide(Table t, String column) {
        boolean fromGet = t.containsColumn("iso3");
        if (!t.containsColumn(column)) throw new IllegalArgumentException("The table has no column " + column + ". It has: " + String.join(", ", t.columnNames()) + ".");
        String by = fromGet ? "iso3" : column, val = fromGet ? column : "value";
        if (!fromGet) for (Column<?> c : t.columns()) if (c instanceof StringColumn s && !s.name().equals(by) && !s.name().equals("period") && s.countUnique() > 1)
            throw new IllegalArgumentException("The table also has several codes of " + s.name() + ". Name one of them in the filter of OECD.query first.");
        StringColumn g = t.stringColumn(by), p = t.stringColumn("period");
        DateColumn d = t.dateColumn("date");
        DoubleColumn v = t.doubleColumn(val);
        TreeMap<LocalDate, String> dates = new TreeMap<>();
        Map<String, Map<LocalDate, Double>> m = new LinkedHashMap<>();
        for (int i = 0; i < t.rowCount(); i++) {
            dates.put(d.get(i), p.get(i));
            Double had = m.computeIfAbsent(g.get(i), k -> new HashMap<>()).put(d.get(i), v.getDouble(i));
            if (had != null) throw new IllegalArgumentException("More than one value for " + g.get(i) + " at " + p.get(i) + ": the table mixes frequencies or series.");
        }
        StringColumn pc = StringColumn.create("period");
        DateColumn dc = DateColumn.create("date");
        DoubleColumn tc = DoubleColumn.create("time");
        dates.forEach((k, x) -> { pc.append(x); dc.append(k); tc.append(decYear(k)); });
        Table out = Table.create(val.equals("value") ? t.name() : val, pc, dc, tc);
        m.forEach((k, s) -> {
            DoubleColumn c = DoubleColumn.create(k);
            for (LocalDate x : dates.keySet()) { Double y = s.get(x); c.append(y == null ? Double.NaN : y); }
            out.addColumns(c);
        });
        return out;
    }

    /** One line per country (or per combination of codes that varies) for one value column; shown in the Plots pane. */
    public static XYChart plot(Table t, String column) {
        XYChart c = Plot.small(cut(column.equals("value") ? TITLES.getOrDefault(t.name(), t.name()) : TITLES.getOrDefault(column, column), 70), "", "");
        c.getStyler().setXAxisDecimalPattern("0");
        List<StringColumn> by = new ArrayList<>();
        if (t.containsColumn("country")) by.add(t.stringColumn("country"));
        else for (Column<?> x : t.columns()) if (x instanceof StringColumn s && !s.name().equals("period") && s.countUnique() > 1) by.add(s);
        DoubleColumn tm = t.doubleColumn("time"), v = t.doubleColumn(column);
        Map<String, TreeMap<Double, Double>> lines = new LinkedHashMap<>();
        for (int i = 0; i < t.rowCount(); i++) {
            if (Double.isNaN(v.getDouble(i))) continue;
            StringJoiner n = new StringJoiner(" ");
            for (StringColumn s : by) n.add(s.name().equals("country") ? s.get(i) : by.size() == 1 ? cut(label(s.name(), s.get(i)), 28) : s.get(i));
            lines.computeIfAbsent(by.isEmpty() ? column : n.toString(), k -> new TreeMap<>()).put(tm.getDouble(i), v.getDouble(i));
        }
        if (lines.isEmpty()) throw new IllegalArgumentException("Nothing to draw: " + column + " has no values.");
        if (lines.size() > 12) throw new IllegalArgumentException(lines.size() + " lines are too many for one chart. Keep some countries or codes first, e.g. OECD.country(t, \"GBR\").");
        Color[] pal = {Plot.BLUE, Plot.ORANGE, new Color(40, 150, 70), new Color(200, 50, 50), new Color(120, 80, 170),
                new Color(0, 150, 160), new Color(140, 140, 140), new Color(170, 110, 40)};
        int k = 0;
        for (var e : lines.entrySet()) {
            double[] x = e.getValue().keySet().stream().mapToDouble(Double::doubleValue).toArray();
            double[] y = e.getValue().values().stream().mapToDouble(Double::doubleValue).toArray();
            Plot.ser(c, e.getKey(), x, y, pal[k++ % pal.length], false).setLineWidth(2f);
        }
        if (k > 1) {
            Plot.compactLegend(c, Styler.LegendPosition.OutsideS);
            c.getStyler().setLegendLayout(Styler.LegendLayout.Horizontal);
            double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;           // room for the legend above the lines
            for (var l : lines.values()) for (double y : l.values()) { lo = Math.min(lo, y); hi = Math.max(hi, y); }
            if (hi > lo) c.getStyler().setYAxisMax(hi + 0.15 * (hi - lo));
        } else c.getStyler().setLegendVisible(false);
        Plot.show(c);
        return c;
    }

    /** The rows between two dates ("" = open end). A year or quarter as end date counts to its last day. */
    public static Table between(Table t, String from, String to) {
        Table out = t;
        if (!period(from).isEmpty()) out = out.where(out.dateColumn("date").isOnOrAfter(periodDate(period(from))));
        if (!period(to).isEmpty()) out = out.where(out.dateColumn("date").isOnOrBefore(periodEnd(period(to))));
        return out;
    }

    /** Only the rows where every number column has a value. */
    public static Table complete(Table t) {
        Table out = t;
        for (String n : t.columnNames()) if (t.column(n) instanceof DoubleColumn) out = out.where(out.doubleColumn(n).isNotMissing());
        return out;
    }

    /** Saves a table as CSV; missing values are left empty. */
    public static void writeCsv(Table t, String file) {
        StringBuilder b = new StringBuilder();
        for (int j = 0; j < t.columnCount(); j++) b.append(j == 0 ? "" : ",").append(quote(t.column(j).name()));
        b.append('\n');
        for (int i = 0; i < t.rowCount(); i++) {
            for (int j = 0; j < t.columnCount(); j++) {
                if (j > 0) b.append(',');
                if (t.column(j) instanceof DoubleColumn d) { if (!Double.isNaN(d.getDouble(i))) b.append(d.getDouble(i)); }
                else b.append(quote(t.column(j).getString(i)));
            }
            b.append('\n');
        }
        try {
            Path p = Path.of(file).toAbsolutePath();
            Files.createDirectories(p.getParent());
            Files.writeString(p, b.toString());
            if (!quiet) System.out.println("saved " + t.rowCount() + " rows to " + p);
        } catch (IOException e) { throw new IllegalStateException("Could not write " + file + ": " + e.getMessage()); }
    }

    private static String quote(String s) { return s.matches("(?s).*[\",\\n].*") ? "\"" + s.replace("\"", "\"\"") + "\"" : s; }

    // ------------------------------------------------------------------ countries and dates

    /** Country codes joined by "+", as in an OECD key; "" for all. */
    static String countryKey(String countries) {
        if (countries == null || countries.isBlank()) throw new IllegalArgumentException("Name at least one country, e.g. \"GBR\", or \"all\".");
        String s = countries.strip();
        if (s.equalsIgnoreCase("all")) return "";
        List<String> parts = new ArrayList<>();
        if (s.contains(",") || s.contains(";")) parts.addAll(List.of(s.split("[,;]")));
        else if (isoByName(s) != null) parts.add(s);
        else parts.addAll(List.of(s.split("[\\s+]+")));
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String p0 : parts) {
            String p = p0.strip(), up = p.toUpperCase(Locale.ROOT);
            if (p.isEmpty()) continue;
            if (p.equalsIgnoreCase("members")) { out.addAll(MEMBERS); continue; }
            String iso = isoByName(p);
            if (iso != null) out.add(iso);
            else if (up.equals("UK")) out.add("GBR");
            else if (up.matches("[A-Z]{2}") && Arrays.asList(Locale.getISOCountries()).contains(up)) out.add(new Locale("", up).getISO3Country());
            else if (up.matches("[A-Z][A-Z0-9_]{1,11}") && (up.equals(p) || up.length() == 3)) out.add(up);        // ISO3 or a group: G7, EA20, OECD
            else throw new IllegalArgumentException("Unknown country \"" + p + "\". Use ISO codes (\"GBR DEU\"), or names separated by commas (\"United Kingdom, Germany\").");
        }
        return String.join("+", out);
    }

    private static final Map<String, String> ISO = new HashMap<>();
    private static String isoByName(String name) {
        if (ISO.isEmpty()) {
            for (String c : Locale.getISOCountries()) { Locale l = new Locale("", c); ISO.put(l.getDisplayCountry(Locale.ENGLISH).toLowerCase(Locale.ROOT), l.getISO3Country()); }
            ISO.put("korea", "KOR"); ISO.put("turkey", "TUR"); ISO.put("czech republic", "CZE"); ISO.put("great britain", "GBR"); ISO.put("euro area", "EA20");
        }
        return ISO.get(name.toLowerCase(Locale.ROOT));
    }

    private static String countryName(String iso, String label) {
        return label.isEmpty() ? iso : label;
    }

    /** A date in the OECD's form: 2000, 2000-Q1, 2000-01 or 2000-01-31; "" and "today" mean no limit. */
    static String period(String s) {
        if (s == null) return "";
        String t = s.strip().toUpperCase(Locale.ROOT);
        if (t.isEmpty() || t.equals("TODAY") || t.equals("NOW")) return "";
        if (t.matches("\\d{4}[- ]?[QS]\\d")) return t.substring(0, 4) + "-" + t.substring(t.length() - 2);
        if (t.matches("\\d{4}[-/M]\\d{1,2}")) return t.substring(0, 4) + "-" + String.format("%02d", Integer.parseInt(t.substring(5)));
        if (t.matches("\\d{4}") || t.matches("\\d{4}-\\d{2}-\\d{2}")) return t;
        throw new IllegalArgumentException("Unrecognised date \"" + s + "\". Use \"2000\", \"2000Q1\", \"2000-01\" or \"today\".");
    }

    /** The first day of an OECD period: 2020, 2020-Q3, 2020-S2, 2020-07, 2020-W05, 2020-07-15. */
    public static LocalDate periodDate(String p) {
        int y = Integer.parseInt(p.substring(0, 4));
        if (p.length() == 4) return LocalDate.of(y, 1, 1);
        String r = p.substring(5);
        if (r.startsWith("Q")) return LocalDate.of(y, 3 * Integer.parseInt(r.substring(1)) - 2, 1);
        if (r.startsWith("S")) return LocalDate.of(y, 6 * Integer.parseInt(r.substring(1)) - 5, 1);
        if (r.startsWith("W")) return LocalDate.of(y, 1, 4).with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, Integer.parseInt(r.substring(1))).with(java.time.DayOfWeek.MONDAY);
        if (r.length() == 2) return LocalDate.of(y, Integer.parseInt(r), 1);
        return LocalDate.parse(p.substring(0, 10));
    }

    private static LocalDate periodEnd(String p) {
        LocalDate d = periodDate(p);
        int months = p.length() == 4 ? 12 : p.contains("Q") ? 3 : p.contains("S") ? 6 : p.length() == 7 ? 1 : 0;
        return months == 0 ? d : d.plusMonths(months).minusDays(1);
    }

    /** A date as a decimal year: 2000-01-01 is 2000.0 and 2000-04-01 is 2000.25. */
    public static double decYear(LocalDate d) {
        return d.getYear() + (d.getMonthValue() - 1) / 12.0 + (d.getDayOfMonth() - 1) / (12.0 * d.lengthOfMonth());
    }

    // ------------------------------------------------------------------ the CSV answers

    /** An OECD CSV answer with labels: each code column is followed by a column with its meaning. */
    static final class Csv {
        String[] head; final List<String[]> rows = new ArrayList<>(); String title = "";

        int col(String id) {
            for (int j = 0; j < head.length; j++) if (head[j].equals(id)) return j;
            throw new IllegalStateException("The OECD's answer has no column " + id + ". Columns: " + String.join(", ", head));
        }
        /** The code columns before TIME_PERIOD: ids are upper case, their labels are not. */
        List<Integer> dimensions() {
            List<Integer> out = new ArrayList<>();
            for (int j = 0; j < col("TIME_PERIOD"); j++)
                if (head[j].matches("[A-Z][A-Z0-9_]*") && !Set.of("DATAFLOW", "STRUCTURE", "STRUCTURE_ID", "STRUCTURE_NAME", "ACTION").contains(head[j])) out.add(j);
            return out;
        }
        String label(String[] r, int c) { return c + 1 < head.length && !head[c + 1].matches("[A-Z][A-Z0-9_]*") ? r[c + 1] : ""; }
    }

    static Csv parseCsv(String text) {
        Csv d = new Csv();
        List<String> f = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean in = false;
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : '\n';
            if (in) {
                if (c != '"') b.append(c);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') { b.append('"'); i++; }
                else in = false;
            } else if (c == '"') in = true;
            else if (c == ',' || c == '\n') {
                f.add(b.toString().strip()); b.setLength(0);
                if (c == '\n') {
                    if (f.size() > 1) { if (d.head == null) d.head = f.toArray(new String[0]); else if (f.size() == d.head.length) d.rows.add(f.toArray(new String[0])); }
                    f.clear();
                }
            } else if (c != '\r') b.append(c);
        }
        if (d.head == null) throw new IllegalStateException("The OECD's answer is not a data table: " + cut(text.strip(), 200));
        for (int j = 0; j < d.head.length; j++) if (d.head[j].equals("STRUCTURE_NAME") && !d.rows.isEmpty()) d.title = d.rows.get(0)[j];
        return d;
    }

    private static Csv fetchData(String flow, String key, String start, String end) { return fetchData(flow, key, start, end, ""); }

    /** null when the OECD has no data for the key. */
    private static Csv fetchData(String flow, String key, String start, String end, String last) {
        StringBuilder u = new StringBuilder(BASE).append("data/").append(flow).append('/').append(key).append("?dimensionAtObservation=AllDimensions");
        if (!period(start).isEmpty()) u.append("&startPeriod=").append(period(start));
        if (!period(end).isEmpty()) u.append("&endPeriod=").append(period(end));
        if (!last.isEmpty()) u.append("&lastNObservations=").append(URLEncoder.encode(last, StandardCharsets.UTF_8));
        String body = fetch(u.append("&format=csvfilewithlabels").toString(), CSV, DATA_AGE);
        if (body.isEmpty()) return null;
        Csv d = parseCsv(body);
        return d.rows.isEmpty() ? null : d;
    }

    // ------------------------------------------------------------------ download and cache

    /** The text at an address, from the cache when fresh; "" when the OECD answers that there is no data. */
    private static String fetch(String url, String accept, Duration maxAge) {
        lastStale = false;
        if (downloader != null) return downloader.apply(url);
        Path file = cacheDir().resolve(UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)) + ".txt");
        try {
            if (Files.exists(file) && Files.getLastModifiedTime(file).toInstant().isAfter(Instant.now().minus(maxAge))) return Files.readString(file);
        } catch (IOException ignored) { }
        if (verbose) System.out.println("OECD: " + url);
        else if (!quiet) System.out.println("OECD: downloading " + cut(url.substring(BASE.length()).replaceAll("\\?.*$", ""), 66) + " ...");
        String why = "";
        for (int attempt = 1; attempt <= 2; attempt++) {
            Answer a = attempt == 1 ? viaJava(url, accept) : viaCurl(url, accept);     // some Windows networks only let curl through
            if (a.status == 200) {
                String body = a.body.startsWith("\uFEFF") ? a.body.substring(1) : a.body;
                try { Files.createDirectories(cacheDir()); Files.writeString(file, body); } catch (IOException ignored) { }
                return body;
            }
            if (a.status == 404 && a.body.replace(" ", "").toLowerCase(Locale.ROOT).contains("norecordsfound")) return "";
            if (a.status == 404) throw new IllegalArgumentException("The OECD does not know this dataset or selection (404): " + url);
            if (a.status == 400 || a.status == 413 || a.status == 414 || a.status == 422)
                throw new IllegalArgumentException("The OECD did not accept the request (" + a.status + "): " + cut(a.body.strip(), 200) + "\n" + url);
            if (a.status == 429 || a.status == 403) { why = "it answered " + a.status + ", which usually means too many downloads in the last hour; wait an hour and try again"; break; }
            if (a.status > 0 || why.isEmpty()) why = a.status > 0 ? "it answered " + a.status : a.body;
        }
        try { if (Files.exists(file)) { lastStale = true; return Files.readString(file); } } catch (IOException ignored) { }
        throw new IllegalStateException("Could not get the data from the OECD (sdmx.oecd.org): " + why + ".");
    }

    private record Answer(int status, String body) {}

    private static Answer viaJava(String url, String accept) {
        try {
            if (http == null) http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpRequest rq = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(90))
                    .header("User-Agent", UA).header("Accept", accept).header("Accept-Language", "en").build();
            HttpResponse<String> rs = http.send(rq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Answer(rs.statusCode(), rs.body());
        } catch (IOException e) {
            return new Answer(0, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Answer(0, "interrupted");
        }
    }

    /** With the curl command, which is part of Windows 10 and 11 (OECD_CURL names another one). */
    private static Answer viaCurl(String url, String accept) {
        String exe = System.getenv("OECD_CURL");
        if (exe == null || exe.isBlank()) exe = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "curl.exe" : "curl";
        Path tmp = null;
        try {
            tmp = Files.createTempFile("njava-oecd", ".txt");
            Process p = new ProcessBuilder(exe, "-s", "-L", "--compressed", "--connect-timeout", "15", "--max-time", "120", "-A", UA,
                    "-H", "Accept: " + accept, "-H", "Accept-Language: en", "-o", tmp.toString(), "-w", "%{http_code}", url).start();
            String code = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            int rc = p.waitFor();
            if (rc != 0) return new Answer(0, "no connection (curl error " + rc + ")");
            return new Answer(Integer.parseInt(code), Files.readString(tmp, StandardCharsets.UTF_8));
        } catch (IOException | NumberFormatException e) {
            return new Answer(0, "no connection");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Answer(0, "interrupted");
        } finally {
            if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
        }
    }

    // ------------------------------------------------------------------ small helpers

    private static StringColumn[] cols(String... names) { return Arrays.stream(names).map(StringColumn::create).toArray(StringColumn[]::new); }
    private static String shortId(String flow) { String[] p = flow.split(","); String id = p.length > 1 ? p[1] : p[0]; return id.substring(id.indexOf('@') + 1); }
    private static String staleNote() { return Out.reading("No connection to the OECD, so this is an older copy from " + cacheDir() + ".") + "\n"; }
    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 3) + "..."; }
    private static double number(String s) { try { return s.isBlank() ? Double.NaN : Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; } }
    private static String minMax(StringColumn p) {
        String a = null, b = null;
        for (String s : p) { if (a == null || s.compareTo(a) < 0) a = s; if (b == null || s.compareTo(b) > 0) b = s; }
        return a == null ? "-" : a + " to " + b;
    }
    private static String str(Object o) { return o == null ? "" : o.toString(); }
    @SuppressWarnings("unchecked") private static Map<String, Object> map(Object o) { return o instanceof Map ? (Map<String, Object>) o : Map.of(); }
    @SuppressWarnings("unchecked") private static List<Object> list(Object o) { return o instanceof List ? (List<Object>) o : List.of(); }
    private static String name(Map<String, Object> m) {
        String n = str(m.get("name"));
        return n.isEmpty() ? str(map(m.get("names")).get("en")) : n;
    }
}
