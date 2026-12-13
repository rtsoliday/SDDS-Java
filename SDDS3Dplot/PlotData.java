package SDDS.java.SDDS3Dplot;

import SDDS.java.SDDS.SDDSFile;
import SDDS.java.SDDS.SDDSUtil;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** One selected page. Rows keep their original numbers, even for an unordered XYZ grid. */
final class PlotData {
    final String[] labels;
    final double[][] values;
    final Range[] ranges = new Range[4];
    final int page, pages, size;
    final int nx, ny;
    String parameters = "", fileName = "";
    boolean estimated;
    final List<PlotData> overlays = new ArrayList<>();
    Range[] shared;
    final double[] positive = new double[4];
    private final int[] order;

    static final class Range {
        final double low, high;

        Range(double low, double high) {
            if (!Double.isFinite(low) || !Double.isFinite(high) || low > high)
                throw new IllegalArgumentException("Expected finite limits in increasing order.");
            this.low = low;
            this.high = high;
        }

        double fraction(double v) {
            if (low == high)
                return 0.5;
            // Avoid overflowing when the limits straddle zero near Double.MAX_VALUE.
            if (!Double.isFinite(high - low))
                return (v / 2 - low / 2) / (high / 2 - low / 2);
            return (v - low) / (high - low);
        }

        double at(double t) {
            return (1 - t) * low + t * high;
        }
    }

    static final class Mapping {
        final String x, y, z, color, kind;

        Mapping(String x, String y, String z, String color) {
            this(x == null ? "grid" : "columns", x, y, z, color);
        }

        Mapping(String kind, String x, String y, String z, String color) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.z = z;
            this.color = color == null ? z : color;
        }

        boolean grid() {
            return kind.equals("grid");
        }
    }

    static final class Source {
        final SDDSFile file;
        final List<String> columns = new ArrayList<>();
        final boolean named, indexed;
        final List<String> arrays = new ArrayList<>();
        final List<String> parameters = new ArrayList<>();

        static Source read(String path) throws IOException {
            SDDSFile file = path == null ? new SDDSFile(System.in) : new SDDSFile(path);
            if (!file.readFile())
                throw new IOException(file.getErrors().trim());
            return new Source(file);
        }

        Source(SDDSFile file) {
            this.file = file;
            if (file.pageCount() < 1)
                throw new IllegalArgumentException("The SDDS file contains no pages.");
            for (String name : file.getColumnNames()) {
                int type = file.getColumnType(file.getColumnIndex(name));
                if (type >= SDDSUtil.SDDS_LONGDOUBLE && type <= SDDSUtil.SDDS_USHORT)
                    columns.add(name);
            }
            named = has("Variable1Name") && has("Variable2Name");
            indexed = has("NumberOfRows") && has("NumberOfColumns");
            for (String name : file.getArrayNames()) {
                int k = file.getArrayIndex(name);
                if (file.getArrayDimensions(k) == 2 && file.getArrayType(k) <= SDDSUtil.SDDS_USHORT)
                    arrays.add(name);
            }
            for (String name : file.getParameterNames())
                if (file.getParameterType(file.getParameterIndex(name)) <= SDDSUtil.SDDS_USHORT)
                    parameters.add(name);
            if (arrays.isEmpty() && columns.isEmpty())
                throw new IllegalArgumentException("At least one numeric SDDS column is required.");

        }

        private boolean has(String name) {
            return file.getParameterIndex(name) >= 0;
        }

        Object parameter(String name, int page) {
            if (!has(name))
                throw new IllegalArgumentException("Missing grid parameter " + name + ".");
            Object v = file.getParameterValue(file.getParameterIndex(name), page, false);
            if (v == null)
                throw new IllegalArgumentException("Missing value for " + name + " on page " + page + ".");
            return v;
        }

        double number(String name, int page) {
            Object v = parameter(name, page);
            if (!(v instanceof Number) || !Double.isFinite(((Number) v).doubleValue()))
                throw new IllegalArgumentException(name + " must be a finite number.");
            return ((Number) v).doubleValue();
        }

        private int dimension(String name, int page) {
            double n = number(name, page);
            if (n < 1 || n > Integer.MAX_VALUE || n != Math.rint(n))
                throw new IllegalArgumentException(name + " must be a positive integer.");
            return (int) n;
        }

        private String label(String name, String units) {
            return units == null || units.isBlank() ? name : name + " (" + units + ")";
        }

        String columnLabel(String name) {
            return label(name, file.getColumnUnits(file.getColumnIndex(name)));
        }

        Mapping automatic(int page) {
            if ((named || indexed) && !columns.isEmpty())
                return defaults(true, page);
            if (!arrays.isEmpty() && columns.size() < 3)
                return new Mapping("array", null, null, arrays.get(0), null);
            if (columns.size() < 3 && file.pageCount() > 1 && columns.size() == 2)
                return new Mapping("pages", columns.get(0), "-", columns.get(1), null);
            if (columns.size() < 3)
                return new Mapping("matrix", "-", null, "*", null);
            return defaults(false, page);
        }

        Mapping defaults(boolean grid, int page) {
            if (grid) {
                String x = named ? parameter("Variable1Name", page).toString() : "";
                String y = named ? parameter("Variable2Name", page).toString() : "";
                for (String c : columns)
                    if (!c.equals(x) && !c.equals(y))
                        return new Mapping(null, null, c, null);
                return new Mapping(null, null, columns.get(0), null);
            }
            if (columns.size() < 3)
                throw new IllegalArgumentException("Select three numeric columns for XYZ mode.");
            return new Mapping(columns.get(0), columns.get(1), columns.get(2), null);
        }

        void validate(Mapping m) {
            if (!m.grid() && !m.kind.equals("columns"))
                return;
            if (m.grid() && !named && !indexed)
                throw new IllegalArgumentException("This file has no grid parameters.");
            String[] fields = m.grid() ? new String[] {m.z, m.color} : new String[] {m.x, m.y, m.z, m.color};
            for (String field : fields)
                if (!columns.contains(field))
                    throw new IllegalArgumentException("No numeric column named " + field + ".");
        }

        double[] column(String name, int page) {
            Object[] raw = file.getColumnValues(file.getColumnIndex(name), page, false);
            double[] a = new double[raw.length];
            for (int i = 0; i < a.length; i++)
                a[i] = ((Number) raw[i]).doubleValue();
            return a;
        }

        PlotData data(Mapping m, int page) {
            if (page < 1 || page > file.pageCount())
                throw new IllegalArgumentException("Page must be between 1 and " + file.pageCount() + ".");
            if (m.kind.equals("array"))
                return Layouts.array(this, m, page);
            if (m.kind.equals("matrix"))
                return Layouts.matrix(this, m, page);
            if (m.kind.equals("pages"))
                return Layouts.pages(this, m);
            validate(m);
            int n = file.getRowCount(page);
            if (n < 1)
                throw new IllegalArgumentException("Page " + page + " has no rows.");
            double[][] v = new double[4][];
            String[] labels = new String[4];
            int[] dims = new int[2];
            if (m.grid()) {
                String[] axes = named ? new String[] {parameter("Variable1Name", page).toString(),
                        parameter("Variable2Name", page).toString()} : new String[] {"Row", "Column"};
                for (int a = 0; a < 2; a++)
                    dims[a] = dimension(named ? axes[a] + "Dimension" :
                            (a == 0 ? "NumberOfRows" : "NumberOfColumns"), page);
                if ((long) dims[0] * dims[1] != n)
                    throw new IllegalArgumentException("Grid " + dims[0] + " x " + dims[1] + " does not match "
                            + n + " rows on page " + page + ". Check dimensions or select XYZ columns.");
                for (int a = 0; a < 2; a++) {
                    String base = axes[a];
                    double start = named ? number(base + "Minimum", page) : 0;
                    double step = named ? number(base + "Interval", page) : 1;
                    if (dims[a] > 1 && step == 0)
                        throw new IllegalArgumentException(base + "Interval cannot be zero for multiple samples.");
                    String units = named ? file.getParameterUnits(file.getParameterIndex(base + "Minimum")) : null;
                    if (named && (units == null || units.isBlank()))
                        units = file.getParameterUnits(file.getParameterIndex(base + "Interval"));
                    labels[a] = label(base, units);
                    v[a] = new double[n];
                    // SDDS contour layout varies the second variable fastest.
                    for (int i = 0; i < n; i++)
                        v[a][i] = start + step * (a == 0 ? i / dims[1] : i % dims[1]);
                }
            } else {
                v[0] = column(m.x, page);
                v[1] = column(m.y, page);
                labels[0] = columnLabel(m.x);
                labels[1] = columnLabel(m.y);
            }
            v[2] = column(m.z, page);
            v[3] = m.z.equals(m.color) ? v[2] : column(m.color, page);
            labels[2] = columnLabel(m.z);
            labels[3] = columnLabel(m.color);
            return new PlotData(v, labels, page, file.pageCount(), dims[0], dims[1]);
        }
    }

    PlotData(double[][] values, String[] labels, int page, int pages, int width, int height) {
        this.values = values;
        this.labels = labels;
        this.page = page;
        this.pages = pages;
        size = values[0].length;
        double[] lo = new double[4], hi = new double[4];
        Arrays.fill(positive, Double.POSITIVE_INFINITY);
        Arrays.fill(lo, Double.POSITIVE_INFINITY);
        Arrays.fill(hi, Double.NEGATIVE_INFINITY);
        for (int i = 0; i < size; i++) {
            if (!finite(i))
                continue;
            for (int a = 0; a < 4; a++) {
                if (values[a][i] > 0)
                    positive[a] = Math.min(positive[a], values[a][i]);
                lo[a] = Math.min(lo[a], values[a][i]);
                hi[a] = Math.max(hi[a], values[a][i]);
            }
        }
        if (lo[0] > hi[0])
            throw new IllegalArgumentException("No finite XYZ and color samples on page " + page + ".");
        for (int a = 0; a < 4; a++)
            ranges[a] = new Range(lo[a], hi[a]);
        if (width == 0) {
            // Never connect unrelated points. Require a complete Cartesian product with no repeats.
            double[] x = sorted(values[0]);
            int xc = unique(x);
            double[] y = xc > 1 && xc <= size / 2 && size % xc == 0 ? sorted(values[1]) : null;
            int yc = y == null ? 0 : unique(y);
            if (xc > 1 && yc > 1 && (long) xc * yc == size) {
                int[] rows = new int[size];
                Arrays.fill(rows, -1);
                width = xc;
                height = yc;
                for (int i = 0; i < size; i++) {
                    int ix = Arrays.binarySearch(x, 0, xc, values[0][i] + 0.0);
                    int iy = Arrays.binarySearch(y, 0, yc, values[1][i] + 0.0);
                    int k = ix * yc + iy;
                    if (rows[k] >= 0) {
                        width = height = 0;
                        break;
                    }
                    rows[k] = i;
                }
                order = width == 0 ? null : rows;
            } else {
                order = null;
            }
        } else {
            order = null;
        }
        nx = width;
        ny = height;
    }

    private static double[] sorted(double[] values) {
        double[] a = values.clone();
        for (int i = 0; i < a.length; i++)
            a[i] += 0.0; // Treat negative and positive zero as the same coordinate.
        Arrays.sort(a);
        return a;
    }

    private static int unique(double[] a) {
        int n = 0;
        for (double v : a) {
            if (!Double.isFinite(v))
                return 0;
            if (n == 0 || v != a[n - 1])
                a[n++] = v;
        }
        return n;
    }

    boolean finite(int i) {
        for (double[] axis : values)
            if (!Double.isFinite(axis[i]))
                return false;
        return true;
    }

    boolean surface() {
        return nx > 1 && ny > 1;
    }

    int row(int i, int j) {
        int k = i * ny + j;
        return order == null ? k : order[k];
    }
}
