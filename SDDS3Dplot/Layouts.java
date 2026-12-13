package SDDS.java.SDDS3Dplot;

import SDDS.java.SDDS.SDDSFile;
import SDDS.java.SDDS.SDDSUtil;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import static SDDS.java.SDDS3Dplot.PlotData.*;

/** Conversions to the same X-slow, Y-fast samples as SDDS parameter grids. */
final class Layouts {
    static Mapping parse(String name, String value) {
        String[] f = value.split(",", -1);
        for (String s : f)
            if (s.isEmpty())
                throw new IllegalArgumentException("A field name is empty.");
        switch (name) {
        case "grid":
            if (f.length <= 2)
                return new Mapping(null, null, f[0], f.length == 2 ? f[1] : null);
            break;
        case "columns":
            if (f.length == 3 || f.length == 4)
                return new Mapping(f[0], f[1], f[2], f.length == 4 ? f[3] : null);
            break;
        case "array":
            if (f.length == 1 || f.length == 3)
                return new Mapping("array", f.length == 1 ? null : f[1], f.length == 1 ? null : f[2], f[0], null);
            break;
        case "matrix":
            if (f.length >= 2)
                return new Mapping("matrix", f[0], null, value.substring(f[0].length() + 1), null);
            break;
        case "pages":
            if (f.length == 3)
                return new Mapping("pages", f[0], f[1], f[2], null);
            break;
        }
        throw new IllegalArgumentException("Invalid -" + name + " mapping. See -usage.");
    }

    static String describe(Mapping m) {
        switch (m.kind) {
        case "array": return m.z + (m.x == null ? "" : "," + m.x + "," + m.y);
        case "matrix": return m.x + "," + m.z;
        default:
            return (m.grid() ? "" : m.x + "," + m.y + ",") + m.z + (m.z.equals(m.color) ? "" : "," + m.color);
        }
    }

    private static double[] numbers(Object[] values, String name) {
        if (values == null || values.length == 0)
            throw new IllegalArgumentException("No values in " + name + ".");
        double[] out = new double[values.length];
        for (int i = 0; i < out.length; i++)
            out[i] = ((Number) values[i]).doubleValue();
        return out;
    }

    private static String arrayLabel(SDDSFile f, String name) {
        String units = f.getArrayUnits(f.getArrayIndex(name));
        return units == null || units.isBlank() ? name : name + " (" + units + ")";
    }

    private static double[] indices(int n) {
        return IntStream.range(0, n).asDoubleStream().toArray();
    }

    static PlotData array(Source s, Mapping m, int page) {
        if (!s.arrays.contains(m.z))
            throw new IllegalArgumentException("Expected a numeric 2D array named " + m.z + ".");
        SDDSFile f = s.file;
        int k = f.getArrayIndex(m.z);
        int[] dims = f.getArrayDim(page, k);
        double[] z = numbers(f.getArrayValues(k, page, false), m.z);
        String[] axes = {m.x, m.y};
        String[] labels = {"Index 1", "Index 2", arrayLabel(f, m.z), arrayLabel(f, m.z)};
        double[][] v = {new double[z.length], new double[z.length], z, z};
        for (int a = 0; a < 2; a++) {
            double[] coords;
            if (axes[a] == null || axes[a].equals("-")) {
                coords = indices(dims[a]);
            } else {
                int id = f.getArrayIndex(axes[a]);
                if (id < 0 || f.getArrayDimensions(id) != 1 || f.getArrayType(id) > SDDSUtil.SDDS_USHORT)
                    throw new IllegalArgumentException("Expected a numeric 1D axis array named " + axes[a] + ".");
                coords = numbers(f.getArrayValues(id, page, false), axes[a]);
                if (coords.length != dims[a])
                    throw new IllegalArgumentException("Axis length mismatch for " + axes[a] + ".");
                labels[a] = arrayLabel(f, axes[a]);
            }
            for (int i = 0; i < z.length; i++)
                v[a][i] = coords[a == 0 ? i / dims[1] : i % dims[1]];
        }
        return new PlotData(v, labels, page, f.pageCount(), dims[0], dims[1]);
    }

    static PlotData matrix(Source s, Mapping m, int page) {
        Set<String> chosen = new LinkedHashSet<>();
        for (String pattern : m.z.split(",")) {
            String regex = Pattern.quote(pattern).replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q");
            Pattern glob = Pattern.compile(regex);
            boolean found = false;
            for (String field : s.columns)
                if (!field.equals(m.x) && glob.matcher(field).matches()) {
                    chosen.add(field);
                    found = true;
                }
            if (!found)
                throw new IllegalArgumentException("No numeric matrix columns match " + pattern + ".");
        }
        int nx = s.file.getRowCount(page), ny = chosen.size();
        if (nx < 1)
            throw new IllegalArgumentException("Empty matrix page " + page + ".");
        boolean index = m.x.equals("-");
        double[] x = index ? indices(nx) : column(s, m.x, page);
        double[][] v = allocate(nx, ny);
        int j = 0;
        for (String field : chosen) {
            double[] values = column(s, field, page);
            for (int i = 0; i < nx; i++) {
                int k = i * ny + j;
                v[0][k] = x[i];
                v[1][k] = j;
                v[2][k] = values[i];
            }
            j++;
        }
        return new PlotData(v, new String[] {index ? "Row" : s.columnLabel(m.x), "Column index", m.z, m.z},
                page, s.file.pageCount(), nx, ny);
    }

    private static double[][] allocate(int nx, int ny) {
        long n = (long) nx * ny;
        if (n < 1 || n > Integer.MAX_VALUE - 8)
            throw new IllegalArgumentException("Empty or oversized grid.");
        double[] z = new double[(int) n];
        return new double[][] {new double[z.length], new double[z.length], z, z};
    }

    private static double[] column(Source s, String field, int page) {
        if (!s.columns.contains(field) || s.file.getRowCount(page) < 1)
            throw new IllegalArgumentException("Expected a nonempty numeric column " + field + " on page " + page + ".");
        return s.column(field, page);
    }

    static PlotData pages(Source s, Mapping m) {
        int ny = s.file.pageCount();
        double[] x = column(s, m.x, 1);
        double[][] v = allocate(x.length, ny);
        boolean index = m.y.equals("-");
        for (int j = 0; j < ny; j++) {
            if (j > 0 && !Arrays.equals(x, column(s, m.x, j + 1)))
                throw new IllegalArgumentException("The X samples differ on page " + (j + 1) + ".");
            double y = index ? j + 1 : s.number(m.y, j + 1);
            double[] z = column(s, m.z, j + 1);
            for (int i = 0; i < x.length; i++) {
                int k = i * ny + j;
                v[0][k] = x[i];
                v[1][k] = y;
                v[2][k] = z[i];
            }
        }
        String ylabel = index ? "Page" : m.y;
        String units = s.file.getParameterUnits(s.file.getParameterIndex(m.y));
        if (!index && units != null && !units.isBlank())
            ylabel += " (" + units + ")";
        String label = s.columnLabel(m.z);
        return new PlotData(v, new String[] {s.columnLabel(m.x), ylabel, label, label}, 1, 1, x.length, ny);
    }

    /** Inverse squared distance in normalized XY. Average coincident observations. */
    static PlotData interpolate(PlotData d, int n) {
        if (n < 2 || n > 512 || (long) n * n * d.size > 500000000L)
            throw new IllegalArgumentException("Choose 2-512 grid samples per axis and at most 500 million distances.");
        if (d.ranges[0].low == d.ranges[0].high || d.ranges[1].low == d.ranges[1].high)
            throw new IllegalArgumentException("Interpolation needs a nonzero span on each axis.");
        double[][] v = allocate(n, n);
        if (d.values[2] != d.values[3])
            v[3] = new double[n * n];
        double[] x = new double[d.size], y = new double[d.size];
        for (int i = 0; i < d.size; i++) {
            x[i] = d.finite(i) ? d.ranges[0].fraction(d.values[0][i]) : Double.NaN;
            y[i] = d.ranges[1].fraction(d.values[1][i]);
        }
        IntStream.range(0, n * n).parallel().forEach(k -> {
            double u = (k / n) / (n - 1.0), w = (k % n) / (n - 1.0);
            v[0][k] = d.ranges[0].at(u);
            v[1][k] = d.ranges[1].at(w);
            double sum = 0, z = 0, color = 0;
            boolean exact = false;
            for (int i = 0; i < x.length; i++) {
                if (!Double.isFinite(x[i]))
                    continue;
                double dx = x[i] - u, dy = y[i] - w;
                double dist = dx * dx + dy * dy;
                if (dist == 0 && !exact) {
                    sum = z = color = 0;
                    exact = true;
                }
                if (exact && dist != 0)
                    continue;
                double weight = exact ? 1 : 1 / dist;
                sum += weight;
                z += weight * d.values[2][i];
                color += weight * d.values[3][i];
            }
            v[2][k] = z / sum;
            v[3][k] = color / sum;
        });
        PlotData result = new PlotData(v, d.labels, d.page, d.pages, n, n);
        result.estimated = true;
        return result;
    }
}
