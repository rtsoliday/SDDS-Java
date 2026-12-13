package SDDS.java.SDDS3Dplot;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static SDDS.java.SDDS3Dplot.PlotData.*;

/** One primary source plus optional comparison files, all using the same mapping. */
final class PlotSeries {
    final Source first;
    final List<Source> sources = new ArrayList<>();
    final List<Path> paths;
    final String name;
    private String cacheKey;
    private Range[] cached;

    PlotSeries(Source first, String name, List<Path> paths) {
        this.first = first;
        this.name = name;
        this.paths = List.copyOf(paths);
        sources.add(first);
    }

    static PlotSeries open(List<Path> paths) throws IOException {
        if (paths.size() > 8)
            throw new IllegalArgumentException("Use at most eight files in one plot.");
        PlotSeries series = new PlotSeries(Source.read(paths.get(0).toString()),
                paths.get(0).getFileName().toString(), paths);
        for (int i = 1; i < paths.size(); i++) {
            Source next = Source.read(paths.get(i).toString());
            if (next.file.pageCount() != 1 && next.file.pageCount() != series.first.file.pageCount())
                throw new IllegalArgumentException("Comparison files need one page or the same number of pages.");
            series.sources.add(next);
        }
        return series;
    }

    void protect(Path target) throws IOException {
        if (Files.exists(target))
            for (Path path : paths)
                if (Files.isSameFile(target, path))
                    throw new IOException("The output would replace an input file.");
    }

    int pages(Mapping m) {
        return m.kind.equals("pages") ? 1 : first.file.pageCount();
    }

    private PlotData layer(int i, Mapping m, int page, PlotRenderer.View v) {
        Source s = sources.get(i);
        int p = s.file.pageCount() == 1 ? 1 : page;
        PlotData d = s.data(m, p);
        if (v.interpolate > 0)
            d = Layouts.interpolate(d, v.interpolate);
        d.fileName = paths.isEmpty() ? name : paths.get(i).getFileName().toString();
        if (!v.parameters.isBlank()) {
            StringJoiner text = new StringJoiner("     ");
            for (String field : v.parameters.equals("*") ? s.file.getParameterNames() : v.parameters.split(",")) {
                String units = s.file.getParameterUnits(s.file.getParameterIndex(field));
                text.add(field + " = " + s.parameter(field, p) + (units == null || units.isBlank() ? "" : " " + units));
            }
            d.parameters = text.toString();
        }
        return d;
    }

    static void extend(Range[] limits, PlotData d, boolean[] log) {
        for (int a = 0; a < 4; a++) {
            double lo = log[a] ? d.positive[a] : d.ranges[a].low, hi = d.ranges[a].high;
            if (!Double.isFinite(lo))
                continue;
            Range r = limits[a];
            limits[a] = r == null ? new Range(lo, hi) : new Range(Math.min(lo, r.low), Math.max(hi, r.high));
        }
    }

    synchronized PlotData data(Mapping m, int page, PlotRenderer.View v) {
        if (page < 1 || page > pages(m))
            throw new IllegalArgumentException("Page must be between 1 and " + pages(m) + ".");
        String key = m.kind + "=" + Layouts.describe(m) + "|" + v.interpolate + Arrays.toString(v.log);
        boolean global = v.fixed && pages(m) > 1;
        boolean scan = global && !key.equals(cacheKey);
        Range[] limits = global && !scan ? cached : new Range[4];
        PlotData main = null;
        for (int i = 0; i < sources.size(); i++) {
            PlotData d = layer(i, m, page, v);
            if (main == null)
                main = d;
            else {
                if (!Arrays.equals(main.labels, d.labels))
                    throw new IllegalArgumentException("Incompatible axes or units in " + d.fileName + ".");
                main.overlays.add(d);
            }
            if (!global || scan)
                extend(limits, d, v.log);
            if (scan)
                for (int p = 1; p <= sources.get(i).file.pageCount(); p++)
                    if (p != page)
                        extend(limits, layer(i, m, p, v), v.log);
        }
        if (scan) {
            cached = limits;
            cacheKey = key;
        }
        main.shared = limits;
        return main;
    }
}
