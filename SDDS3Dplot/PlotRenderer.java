package SDDS.java.SDDS3Dplot;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.Locale;

/** Orthographic projection and a software depth buffer shared by Swing and file export. */
final class PlotRenderer {
    enum Mode { Auto, Surface, Points, Bars, Contour, Heatmap, Waterfall, Wireframe, Trajectory }
    enum Background {
        Midnight(0x101c2e), White(0xffffff), Grey(0xe5e9ed), Black(0x000000);

        final int rgb;
        Background(int rgb) { this.rgb = rgb; }
    }
    enum Palette {
        Ocean(0x404091, 0x306bc3, 0x159bcc, 0x19bfaf, 0x7bdb94, 0xf4eb72, 0xffae50),
        Viridis(0x440154, 0x443983, 0x31688e, 0x21918c, 0x35b779, 0x90d743, 0xfde725),
        Inferno(0x180f3d, 0x51127c, 0x932667, 0xce4746, 0xf88226, 0xfcca50, 0xfcffa4),
        Diverging(0x3354a1, 0x549add, 0xa5d6ef, 0xf6f6ed, 0xfbc783, 0xe97051, 0xa62740),
        Grey(0x343740, 0xf7fafc);

        private final int[] table = new int[1024];

        Palette(int... stops) {
            for (int i = 0; i < table.length; i++) {
                double p = (double) i * (stops.length - 1) / (table.length - 1);
                int k = Math.min((int) p, stops.length - 2);
                int rgb = 0;
                for (int shift = 0; shift <= 16; shift += 8) {
                    int a = (stops[k] >> shift) & 255, b = (stops[k + 1] >> shift) & 255;
                    rgb |= (int) Math.round(a + (p - k) * (b - a)) << shift;
                }
                table[i] = rgb;
            }
        }

        int rgb(double f) {
            return table[(int) (Math.max(0, Math.min(1, f)) * (table.length - 1))];
        }
    }

    static final class View {
        boolean[] log = new boolean[4];
        String[] labels = {"", "", "", ""};
        String title = "", annotation = "", parameters = "", fontName = Font.SANS_SERIF;
        int fontSize, contours, interpolate, delay = 500, refresh, width = 1200, height = 850;
        boolean lighting, fixed, reverse, preview, loop = true, accelerated;
        double opacity = 1;
        int[] custom;
        int probe = -1, other = -1;
        double[] region;
        double azimuth = 37, elevation = 31, zoom = 1, dx, dy;
        int pointSize = 5;
        boolean mesh = true, axes = true;
        Mode mode = Mode.Auto;
        Palette palette = Palette.Ocean;
        Background background = Background.Midnight;
        PlotData.Range[] limits = new PlotData.Range[4];

        View() {}

        View(View v) {
            copy(v);
        }

        void copy(View v) {
            labels = v.labels.clone();
            log = v.log.clone();
            title = v.title;
            annotation = v.annotation;
            parameters = v.parameters;
            fontName = v.fontName;
            fontSize = v.fontSize;
            contours = v.contours;
            interpolate = v.interpolate;
            delay = v.delay;
            refresh = v.refresh;
            width = v.width;
            height = v.height;
            lighting = v.lighting;
            fixed = v.fixed;
            reverse = v.reverse;
            preview = v.preview;
            loop = v.loop;
            accelerated = v.accelerated;
            opacity = v.opacity;
            custom = v.custom;
            probe = v.probe;
            other = v.other;
            region = v.region;
            azimuth = v.azimuth;
            elevation = v.elevation;
            zoom = v.zoom;
            dx = v.dx;
            dy = v.dy;
            pointSize = v.pointSize;
            mesh = v.mesh;
            axes = v.axes;
            mode = v.mode;
            palette = v.palette;
            background = v.background;
            limits = v.limits.clone();
        }
    }

    static final class Frame {
        final BufferedImage image;
        private final int[] rows;
        final PlotData data;
        boolean preview;

        Frame(int width, int height, PlotData data) {
            image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            rows = new int[width * height];
            this.data = data;
        }

        int pick(int x, int y) {
            if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight())
                return -1;
            return rows[y * image.getWidth() + x] - 1;
        }
    }

    private static final double Z = .68;
    private final int width, height;
    private final PlotData data;
    private final View view;
    private final Frame frame;
    private final int[] pixels;
    private final float[] depth;
    private final PlotData.Range[] ranges = new PlotData.Range[4];
    private final double ca, sa, ce, se, scale, cx, cy;
    private final double[] x, y, z, color;
    private final Color ink, muted, grid, background;
    private final int font;
    private final boolean surface, bars;
    private final Mode mode;
    private final double[] level;
    private final int[] table;
    private final int tint;
    private final double[] lower = new double[4], spanLog = new double[4];
    private final int[] layerColors = {0xff845e, 0x9c8bff, 0x57d2e6, 0xf1c54f, 0xca88bd, 0x88dc72, 0xf167a4};

    static Frame render(PlotData data, View view, String title, int width, int height) {
        PlotRenderer renderer = new PlotRenderer(data, view, width, height, null, -1);
        return renderer.draw(title);
    }

    private PlotRenderer(PlotData data, View view, int width, int height, PlotData.Range[] common, int layer) {
        this.data = data;
        this.view = view;
        this.width = width;
        this.height = height;
        mode = view.mode == Mode.Auto ? (data.surface() ? Mode.Surface : Mode.Points) : view.mode;
        bars = mode == Mode.Bars;
        surface = mode == Mode.Surface || mode == Mode.Contour || mode == Mode.Heatmap;
        if (!data.surface() && (surface || bars || mode == Mode.Wireframe || mode == Mode.Waterfall))
            throw new IllegalArgumentException("This mode needs a complete rectangular grid. Use points or enable IDW interpolation.");
        tint = layer < 0 ? -1 : layerColors[layer];
        table = view.custom == null ? null : ramp(view.custom);
        frame = new Frame(width, height, data);
        pixels = ((DataBufferInt) frame.image.getRaster().getDataBuffer()).getData();
        depth = new float[pixels.length];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        frame.preview = view.preview;
        int length = data.size + (bars ? 8 : 0);
        x = new double[length];
        y = new double[length];
        z = new double[length];
        color = new double[length];
        level = new double[length];
        for (int a = 0; a < 4; a++) {
            PlotData.Range auto = common != null ? common[a] : data.shared != null ? data.shared[a] : data.ranges[a];
            PlotData.Range r = view.limits[a] == null ? auto : view.limits[a];
            if (r == null)
                throw new IllegalArgumentException("No positive samples for log " + label(a) + ".");
            if (view.log[a]) {
                double low = view.limits[a] == null && common == null && data.shared == null ? data.positive[a] : r.low;
                if (!(low > 0 && low <= r.high))
                    throw new IllegalArgumentException("Log scale needs positive values for " + label(a) + ".");
                r = new PlotData.Range(low, r.high);
                lower[a] = Math.log(low);
                spanLog[a] = Math.log(r.high) - lower[a];
            } else if (bars && a == 2 && view.limits[a] == null) {
                r = new PlotData.Range(Math.min(0, r.low), Math.max(0, r.high));
            }
            ranges[a] = r;
        }
        boolean flat = mode == Mode.Heatmap || mode == Mode.Contour;
        double az = flat ? 0 : view.azimuth, el = flat ? 90 : view.elevation;
        ca = Math.cos(Math.toRadians(az));
        sa = Math.sin(Math.toRadians(az));
        ce = Math.cos(Math.toRadians(el));
        se = Math.sin(Math.toRadians(el));
        font = view.fontSize > 0 ? view.fontSize : Math.max(11, Math.min(32, Math.min(width / 63, height / 49)));
        double span = Math.abs(ca) + Math.abs(sa);
        double pad = view.axes ? font : 0;
        double extra = data.parameters.isEmpty() ? 0 : 1.8 * font;
        scale = view.zoom * Math.min(Math.max(80, width - 20 * pad) / (2 * span),
                Math.max(80, height - 13 * font - extra) / (2 * (span * Math.abs(se) + Z * ce)));
        cx = width * (.5 + view.dx) - 1.4 * pad;
        cy = height * (.5 + view.dy) + .5 * font + .5 * extra;
        boolean dark = view.background == Background.Midnight || view.background == Background.Black;
        background = new Color(view.background.rgb);
        ink = new Color(dark ? 0xf1f6ff : 0x142b44);
        muted = new Color(dark ? 0xb2c5df : 0x425872);
        grid = new Color(dark ? 0x34465e : 0xc1cdd9);
    }

    private double screenX(double u, double v) {
        return cx + scale * (ca * u + sa * v);
    }

    private double screenY(double u, double v, double w) {
        return cy + scale * (se * (sa * u - ca * v) - ce * w);
    }

    private Frame draw(String title) {
        Graphics2D g = frame.image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(background);
            g.fillRect(0, 0, width, height);
            if (view.axes && mode != Mode.Contour && mode != Mode.Heatmap)
                walls(g);
            int count = layers();
            markers(g);
            if (view.axes) {
                axes(g);
                legend(g);
            }
            g.setColor(ink);
            g.setFont(new Font(view.fontName, Font.BOLD, font + 4));
            g.drawString(fit(g, view.title.isEmpty() ? title : view.title, width - 4 * font), 2 * font, 3 * font);
            g.setColor(muted);
            g.setFont(new Font(view.fontName, Font.PLAIN, font));
            String type = (data.estimated ? "Interpolated " : "") + mode
                    + (data.surface() ? "  " + data.nx + " \u00d7 " + data.ny : "");
            String info = "Page " + data.page + " / " + data.pages + "     \u00b7     " + type
                    + "     \u00b7     " + String.format(Locale.ROOT, "%,d", count) + " samples";
            g.drawString(fit(g, info, width - 4 * font), 2 * font, 5 * font - 2);
            if (!data.parameters.isEmpty())
                g.drawString(fit(g, data.parameters, width - 4 * font), 2 * font, 6 * font + 3);
            if (!view.annotation.isEmpty())
                g.drawString(fit(g, view.annotation, width - 4 * font), 2 * font, height - font);
            for (int i = 0; i < data.overlays.size(); i++) {
                g.setColor(new Color(layerColors[i]));
                String key = data.overlays.get(i).fileName;
                g.drawString(fit(g, key, width / 3), 2 * font, height - (i + 3) * font * 3 / 2);
            }
            if (count == 0) {
                String warning = "No samples inside the selected ranges";
                g.drawString(warning, (width - g.getFontMetrics().stringWidth(warning)) / 2, height / 2);
            }
        } finally {
            g.dispose();
        }
        return frame;
    }

    // Keep the nearest face of each file. Transparent surface order can change
    // at every pixel when two or more surfaces intersect.
    private int layers() {
        int n = data.overlays.size() + 1;
        boolean translucent = view.opacity < 1;
        int[] base = translucent ? pixels.clone() : null;
        float[][] distances = new float[n][];
        int[][] colors = new int[n][];
        int count = paintLayer();
        distances[0] = depth;
        colors[0] = pixels;
        for (int i = 1; i < n; i++) {
            PlotRenderer layer = new PlotRenderer(data.overlays.get(i - 1), view, width, height, ranges, i - 1);
            layer.paintLayer();
            if (translucent) {
                distances[i] = layer.depth;
                colors[i] = layer.pixels;
            } else {
                for (int k = 0; k < pixels.length; k++)
                    if (layer.depth[k] != Float.NEGATIVE_INFINITY && layer.depth[k] >= depth[k]) {
                        pixels[k] = layer.pixels[k];
                        depth[k] = layer.depth[k];
                    }
            }
        }
        if (translucent) {
            int[] order = new int[n];
            for (int k = 0; k < pixels.length; k++) {
                int hits = 0;
                for (int i = 0; i < n; i++) {
                    if (distances[i][k] == Float.NEGATIVE_INFINITY)
                        continue;
                    int j = hits++;
                    while (j > 0 && distances[order[j - 1]][k] > distances[i][k]) {
                        order[j] = order[j - 1];
                        j--;
                    }
                    order[j] = i;
                }
                int rgb = base[k];
                for (int j = 0; j < hits; j++)
                    rgb = blend(rgb, colors[order[j]][k], view.opacity);
                pixels[k] = rgb;
            }
        }
        return count;
    }

    private static int blend(int a, int b, double fraction) {
        int k = Math.max(0, Math.min(256, (int) Math.round(256 * fraction)));
        int m = 256 - k;
        return ((((a & 0xff00ff) * m + (b & 0xff00ff) * k) >>> 8) & 0xff00ff)
                | ((((a & 0xff00) * m + (b & 0xff00) * k) >>> 8) & 0xff00);
    }

    private static int[] ramp(int[] stops) {
        int[] colors = new int[1024];
        for (int i = 0; i < colors.length; i++) {
            double p = i * (stops.length - 1.0) / (colors.length - 1);
            int k = Math.min(stops.length - 2, (int) p);
            colors[i] = blend(stops[k], stops[k + 1], p - k);
        }
        return colors;
    }

    private int rgb(double t) {
        if (tint >= 0)
            return blend(0x101725, tint, .55 + .45 * t);
        return table == null ? view.palette.rgb(t) : table[(int) (Math.min(1, Math.max(0, t)) * (table.length - 1))];
    }

    private String label(int axis) {
        String label = view.labels[axis].isBlank() ? data.labels[axis] : view.labels[axis];
        return view.log[axis] ? "log " + label : label;
    }

    private String axisTick(int a, double t) {
        if (!view.log[a])
            return tick(ranges[a], t);
        double value = Math.exp(lower[a] + t * spanLog[a]);
        return tick(new PlotData.Range(value, value), 0);
    }

    private double unit(int a, double value) {
        if (!view.log[a])
            return ranges[a].fraction(value);
        if (value <= 0)
            return Double.NaN;
        return spanLog[a] == 0 ? .5 : (Math.log(value) - lower[a]) / spanLog[a];
    }

    private int paintLayer() {
        int count = project();
        int sx = view.preview ? Math.max(1, data.nx / 120) : 1;
        int sy = view.preview ? Math.max(1, data.ny / 120) : 1;
        int stride = view.preview ? Math.max(1, data.size / 30000) : 1;
        if (surface) {
            for (int i = 0; i + 1 < data.nx; i += sx) {
                int ii = Math.min(data.nx - 1, i + sx);
                for (int j = 0; j + 1 < data.ny; j += sy) {
                    int jj = Math.min(data.ny - 1, j + sy);
                    int a = data.row(i, j), b = data.row(ii, j);
                    int c = data.row(i, jj), d = data.row(ii, jj);
                    triangle(a, b, c, i, j);
                    triangle(d, c, b, ii, jj);
                }
            }
        } else if (bars || mode == Mode.Waterfall || mode == Mode.Wireframe) {
            for (int i = 0; i < data.nx; i += sx)
                for (int j = 0; j < data.ny; j += sy) {
                    int row = data.row(i, j);
                    if (bars) {
                        bar(i, j, row);
                        continue;
                    }
                    if (i >= sx)
                        segment(data.row(i - sx, j), row);
                    if (mode == Mode.Wireframe && j >= sy)
                        segment(data.row(i, j - sy), row);
                }
        } else if (mode == Mode.Trajectory) {
            for (int i = stride; i < data.size; i += stride)
                segment(i - stride, i);
        }
        if (mode == Mode.Points || mode == Mode.Surface)
            for (int i = 0; i < data.size; i += stride)
                if (Double.isFinite(z[i]))
                    point(i, surface ? 1 : view.pointSize);
        return count;
    }

    private int project() {
        java.util.stream.IntStream rows = java.util.stream.IntStream.range(0, data.size);
        if (data.size >= 100000)
            rows = rows.parallel();
        return rows.map(i -> {
            z[i] = Double.NaN;
            if (!data.finite(i))
                return 0;
            double u = 2 * unit(0, data.values[0][i]) - 1, v = 2 * unit(1, data.values[1][i]) - 1;
            double w = 2 * unit(2, data.values[2][i]) - 1;
            double c = unit(3, data.values[3][i]);
            if (!(Math.abs(u) <= 1 && Math.abs(v) <= 1 && Math.abs(w) <= 1) || Double.isNaN(c))
                return 0;
            level[i] = (w + 1) * .5;
            color[i] = Math.min(1, Math.max(0, c));
            vertex(i, u, v, w * Z);
            return 1;
        }).sum();
    }

    private void vertex(int i, double u, double v, double w) {
        x[i] = screenX(u, v);
        y[i] = screenY(u, v, w);
        z[i] = ce * (sa * u - ca * v) + se * w;
    }

    private void segment(int a, int b) {
        if (!Double.isFinite(z[a]) || !Double.isFinite(z[b]))
            return;
        int n = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x[b] - x[a]), Math.abs(y[b] - y[a]))));
        int radius = mode == Mode.Wireframe ? 0 : Math.max(0, (view.pointSize - 2) / 3);
        for (int j = 0; j <= n; j++) {
            double t = (double) j / n;
            int px = (int) Math.round(x[a] + t * (x[b] - x[a]));
            int py = (int) Math.round(y[a] + t * (y[b] - y[a]));
            double d = z[a] + t * (z[b] - z[a]);
            int rgb = rgb(color[a] + t * (color[b] - color[a]));
            for (int yy = Math.max(0, py - radius); yy <= Math.min(height - 1, py + radius); yy++)
                for (int xx = Math.max(0, px - radius); xx <= Math.min(width - 1, px + radius); xx++) {
                    int k = yy * width + xx;
                    if (d >= depth[k]) {
                        depth[k] = (float) d;
                        pixels[k] = rgb;
                        frame.rows[k] = (t < .5 ? a : b) + 1;
                    }
                }
        }
    }

    private int barRow;
    private double faceLight;

    private double radius(int axis, int i, int j) {
        double[] v = data.values[axis];
        int k = axis == 0 ? i : j, n = axis == 0 ? data.nx : data.ny;
        double center = unit(axis, v[data.row(i, j)]), spacing = 1;
        for (int d = -1; d <= 1; d += 2) {
            if (k + d < 0 || k + d >= n)
                continue;
            int adjacent = axis == 0 ? data.row(i + d, j) : data.row(i, j + d);
            double distance = Math.abs(center - unit(axis, v[adjacent]));
            if (Double.isFinite(distance))
                spacing = Math.min(spacing, distance);
        }
        return .8 * spacing;
    }

    private void bar(int i, int j, int row) {
        if (!Double.isFinite(z[row]))
            return;
        double u = unit(0, data.values[0][row]) * 2 - 1, v = unit(1, data.values[1][row]) * 2 - 1;
        double dx = radius(0, i, j), dy = radius(1, i, j);
        double base = view.log[2] ? 0 : Math.min(1, Math.max(0, unit(2, 0)));
        int start = data.size;
        barRow = row;
        for (int k = 0; k < 8; k++) {
            double height = k < 4 ? base : level[row];
            vertex(start + k, u + ((k & 1) == 0 ? -dx : dx), v + ((k & 2) == 0 ? -dy : dy), (2 * height - 1) * Z);
            color[start + k] = color[row];
        }
        face(0, 1, 2, 3, .85);
        face(4, 5, 6, 7, 1);
        face(0, 1, 4, 5, .79);
        face(2, 3, 6, 7, .79);
        face(0, 2, 4, 6, .6);
        face(1, 3, 5, 7, .6);
    }

    private void face(int a, int b, int c, int d, double light) {
        int k = data.size;
        faceLight = light;
        triangle(k + a, k + b, k + c, 0, 0);
        triangle(k + d, k + c, k + b, 0, 0);
    }

    private void markers(Graphics2D g) {
        if (view.region != null) {
            g.setColor(new Color(255, 219, 100, 155));
            for (int i = 0; i < data.size; i++)
                if (Double.isFinite(z[i]) && Analysis.inside(data, view.region, i))
                    g.fillRect((int) x[i], (int) y[i], data.size > 30000 ? 1 : 3, data.size > 30000 ? 1 : 3);
        }
        g.setStroke(new BasicStroke(2));
        for (int i : new int[] {view.probe, view.other}) {
            if (i >= 0 && i < data.size && Double.isFinite(z[i])) {
                g.setColor(Color.BLACK);
                g.drawOval((int) x[i] - 7, (int) y[i] - 7, 14, 14);
                g.setColor(Color.WHITE);
                g.drawOval((int) x[i] - 5, (int) y[i] - 5, 10, 10);
            }
        }
        if (view.probe >= 0 && view.other >= 0 && view.probe < data.size && view.other < data.size
                && Double.isFinite(z[view.probe]) && Double.isFinite(z[view.other]))
            g.drawLine((int) x[view.probe], (int) y[view.probe], (int) x[view.other], (int) y[view.other]);
    }

    private void point(int row, int diameter) {
        int px = (int) Math.round(x[row]), py = (int) Math.round(y[row]);
        int radius = diameter / 2;
        int rgb = rgb(color[row]);
        for (int yy = Math.max(0, py - radius); yy <= Math.min(height - 1, py + radius); yy++) {
            for (int xx = Math.max(0, px - radius); xx <= Math.min(width - 1, px + radius); xx++) {
                int index = yy * width + xx;
                if ((xx - px) * (xx - px) + (yy - py) * (yy - py) <= diameter * diameter * .25
                        && (surface ? frame.rows[index] == 0 : z[row] >= depth[index])) {
                    pixels[index] = rgb;
                    depth[index] = (float) z[row];
                    frame.rows[index] = row + 1;
                }
            }
        }
    }

    // Interpolate color and depth in the plane of each triangle. The two edges
    // meeting at a are grid lines. The opposite edge is an internal diagonal.
    private void triangle(int a, int b, int c, int i, int j) {
        if (!Double.isFinite(z[a]) || !Double.isFinite(z[b]) || !Double.isFinite(z[c]))
            return;
        double bx = x[b] - x[a], by = y[b] - y[a], cx = x[c] - x[a], cy = y[c] - y[a];
        double area = bx * cy - by * cx;
        if (Math.abs(area) < 1e-10)
            return;
        int left = Math.max(0, (int) Math.ceil(Math.min(x[a], Math.min(x[b], x[c]))));
        int right = Math.min(width - 1, (int) Math.max(x[a], Math.max(x[b], x[c])));
        int top = Math.max(0, (int) Math.ceil(Math.min(y[a], Math.min(y[b], y[c]))));
        int bottom = Math.min(height - 1, (int) Math.max(y[a], Math.max(y[b], y[c])));
        boolean mesh = view.mesh && mode == Mode.Surface;
        double edgeB = mesh && i % Math.max(1, (data.nx + 29) / 30) == 0
                ? 1.1 * Math.hypot(cx, cy) / Math.abs(area) : 0;
        double edgeC = mesh && j % Math.max(1, (data.ny + 29) / 30) == 0
                ? 1.1 * Math.hypot(bx, by) / Math.abs(area) : 0;
        int lines = mode == Mode.Contour && view.contours == 0 ? 12 : view.contours;
        double du = level[b] - level[a], dv = level[c] - level[a];
        double gradient = Math.hypot(du * cy - dv * by, dv * bx - du * cx) / Math.abs(area);
        double light = bars ? faceLight : 1;
        if (view.lighting && mode == Mode.Surface) {
            double bz = (z[b] - z[a]) * scale, cz = (z[c] - z[a]) * scale;
            double nx = by * cz - cy * bz, ny = cx * bz - bx * cz;
            double cos = (.8 * area - .35 * nx - .48 * ny) * Math.signum(area)
                    / Math.sqrt(area * area + nx * nx + ny * ny);
            light = .49 + .51 * Math.max(0, cos);
        }
        for (int py = top; py <= bottom; py++) {
            for (int px = left; px <= right; px++) {
                double dx = px - x[a], dy = py - y[a];
                double u = (dx * cy - dy * cx) / area;
                double v = (dy * bx - dx * by) / area;
                double w = 1 - u - v;
                if (u < -1e-8 || v < -1e-8 || w < -1e-8)
                    continue;
                int index = py * width + px;
                double d = w * z[a] + u * z[b] + v * z[c];
                if (d < depth[index])
                    continue;
                int rgb = rgb(w * color[a] + u * color[b] + v * color[c]);
                if (!bars && lines > 0) {
                    double h = (level[a] + u * du + v * dv) * (lines + 1);
                    double nearest = Math.rint(h);
                    double distance = nearest >= 1 && nearest <= lines && gradient > 0
                            ? Math.abs(h - nearest) / (gradient * (lines + 1)) : Double.MAX_VALUE;
                    double coverage = Math.min(1, Math.max(0, 1.28 - distance));
                    if (mode == Mode.Contour && tint >= 0 && coverage == 0)
                        continue;
                    if (mode == Mode.Contour)
                        rgb = blend(background.getRGB(), rgb, coverage);
                    else if (coverage > 0)
                        rgb = blend(rgb, ink.getRGB(), .85 * coverage);
                }
                if (light < 1)
                    rgb = blend(0, rgb, light);
                if (u < edgeB || v < edgeC) {
                    double distance = Math.min(edgeB > 0 ? u / edgeB : 1, edgeC > 0 ? v / edgeC : 1);
                    int shade = (int) (180 + 76 * distance);
                    rgb = (((rgb & 0xff00ff) * shade >>> 8) & 0xff00ff)
                            | (((rgb & 0xff00) * shade >>> 8) & 0xff00);
                }
                pixels[index] = rgb;
                depth[index] = (float) d;
                frame.rows[index] = bars ? barRow + 1 : (w >= u && w >= v ? a : u >= v ? b : c) + 1;
            }
        }
    }

    private void line(Graphics2D g, double x, double y, double z, double u, double v, double w) {
        g.drawLine((int) screenX(x, y), (int) screenY(x, y, z), (int) screenX(u, v), (int) screenY(u, v, w));
    }

    private void walls(Graphics2D g) {
        double fx = sa >= 0 ? -1 : 1, fy = ca >= 0 ? 1 : -1;
        double base = se >= 0 ? -Z : Z;
        g.setColor(grid);
        for (int k = 0; k <= 4; k++) {
            double t = k * .5 - 1;
            line(g, t, -1, base, t, 1, base);
            line(g, -1, t, base, 1, t, base);
            if (Math.abs(ce) > .05) {
                line(g, fx, t, -Z, fx, t, Z);
                line(g, t, fy, -Z, t, fy, Z);
                line(g, fx, -1, t * Z, fx, 1, t * Z);
                line(g, -1, fy, t * Z, 1, fy, t * Z);
            }
        }
    }

    private void flatAxes(Graphics2D g) {
        int left = (int) Math.round(cx - scale), bottom = (int) Math.round(cy + scale);
        int side = (int) Math.round(2 * scale);
        g.setColor(grid);
        g.drawRect(left, bottom - side, side, side);
        g.setFont(new Font(view.fontName, Font.PLAIN, font));
        g.setColor(muted);
        int max = 0, ticks = side > 25 * font ? 4 : 2;
        for (int k = 0; k <= ticks; k++) {
            double t = (double) k / ticks;
            int offset = (int) Math.round(t * side);
            String a = axisTick(0, t), b = axisTick(1, t);
            int len = g.getFontMetrics().stringWidth(b);
            max = Math.max(max, len);
            g.drawString(a, left + offset - g.getFontMetrics().stringWidth(a) / 2, bottom + 2 * font);
            g.drawString(b, left - len - font, bottom - offset + font / 3);
        }
        g.setFont(new Font(view.fontName, Font.BOLD, font));
        g.setColor(ink);
        String a = fit(g, label(0), side), b = fit(g, label(1), side);
        g.drawString(a, (int) cx - g.getFontMetrics().stringWidth(a) / 2, bottom + 4 * font);
        Graphics2D rotated = (Graphics2D) g.create();
        rotated.translate(Math.max(font, left - max - 3 * font), cy);
        rotated.rotate(-Math.PI / 2);
        rotated.drawString(b, -g.getFontMetrics().stringWidth(b) / 2, 0);
        rotated.dispose();
    }

    private void axes(Graphics2D g) {
        if (mode == Mode.Heatmap || mode == Mode.Contour || (ce < 1e-8 && ca > .99999 && se > 0)) {
            flatAxes(g);
            return;
        }
        double nx = sa >= 0 ? 1 : -1, ny = ca >= 0 ? -1 : 1;
        double base = se >= 0 ? -Z : Z;
        double zx = ca >= 0 ? -1 : 1, zy = sa >= 0 ? -1 : 1;
        java.util.List<Rectangle> used = new java.util.ArrayList<>();
        for (int a = 0; a < 3; a++) {
            double length = a == 0 ? Math.hypot(ca, se * sa) :
                    a == 1 ? Math.hypot(sa, se * ca) : ce * Z;
            if (length * scale < 3 * font)
                continue;
            // Offsets point outwards from the projected base edges, including in a top view.
            double side = a == 0 ? sa * ny : ca * nx;
            double horizontal = Math.abs(se) * side / length;
            double vertical = (se >= 0 ? 1 : -1) * Math.abs(a == 0 ? ca : sa) / length;
            int ticks = length * scale > 12 * font ? 4 : 2;
            for (int k = 0; k <= ticks + 1; k++) {
                boolean name = k > ticks;
                if (!name && ranges[a].low == ranges[a].high && k != ticks / 2)
                    continue;
                double t = name ? 0 : 2.0 * k / ticks - 1;
                double u = a == 0 ? t : a == 1 ? nx : zx;
                double v = a == 0 ? ny : a == 1 ? t : zy;
                double w = a == 2 ? t * Z : base;
                double px = screenX(u, v), py = screenY(u, v, w);
                g.setFont(new Font(view.fontName, name ? Font.BOLD : Font.PLAIN, font));
                g.setColor(name ? ink : muted);
                String label = name ? fit(g, label(a), (int) Math.min(16 * font, 1.6 * length * scale))
                        : axisTick(a, (t + 1) / 2);
                int len = g.getFontMetrics().stringWidth(label);
                if (a == 2) {
                    px -= font + len / 2.0;
                    if (name)
                        py -= 2 * font + Z * scale * ce;
                } else {
                    px += horizontal * (name ? 3.5 : 1) * font
                            + Math.signum(side) * Math.min(1, 4 * Math.abs(horizontal)) * len / 2;
                    py += vertical * (name ? 3.9 : 1.7) * font;
                }
                Rectangle box = new Rectangle((int) (px - len / 2.0) - 2, (int) py - font / 2 - 2,
                        len + 4, font + 4);
                if (name || used.stream().noneMatch(box::intersects)) {
                    g.drawString(label, box.x + 2, (int) (py + font * .35));
                    used.add(box);
                }
            }
        }
    }

    private void legend(Graphics2D g) {
        int x = width - 9 * font, h = height / 2, y = (height - h) / 2;
        g.setFont(new Font(view.fontName, Font.BOLD, font));
        g.setColor(ink);
        g.drawString(fit(g, label(3), 10 * font), x - font, y - 2 * font);
        for (int k = 0; k < h; k++) {
            double t = ranges[3].low == ranges[3].high ? .5 : 1.0 - (double) k / (h - 1);
            g.setColor(new Color(rgb(t)));
            g.drawLine(x, y + k, x + font, y + k);
        }
        g.setColor(muted);
        g.setFont(new Font(view.fontName, Font.PLAIN, font));
        for (int k = 0; k <= 4; k++) {
            if (ranges[3].low == ranges[3].high && k != 2)
                continue;
            int py = y + h - k * h / 4;
            g.drawLine(x + font + 2, py, x + font + 5, py);
            String label = axisTick(3, k / 4.0);
            int left = x + font + 9;
            if (g.getFontMetrics().stringWidth(label) > width - left - 3)
                left = x - 8 - g.getFontMetrics().stringWidth(label);
            g.drawString(label, left, py + font / 3);
        }
    }

    static String tick(PlotData.Range range, double t) {
        double v = range.at(t);
        if (v == 0)
            return "0";
        double span = range.high - range.low;
        int digits = span == 0 ? 3 : Math.min(16, Math.max(3,
                1 + (int) Math.ceil(Math.log10(Math.abs(v)) - Math.log10(span))));
        if (Math.abs(v) >= 1e5 || Math.abs(v) < .001)
            return String.format(Locale.ROOT, "%." + digits + "e", v);
        int decimals = Math.max(0, digits - (int) Math.floor(Math.log10(Math.abs(v))));
        if (decimals == 0)
            return String.format(Locale.ROOT, "%.0f", v);
        return String.format(Locale.ROOT, "%." + decimals + "f", v).replaceFirst("\\.?0+$", "");
    }

    private static String fit(Graphics2D g, String text, int width) {
        if (g.getFontMetrics().stringWidth(text) <= width)
            return text;
        int n = text.length();
        while (n > 1 && g.getFontMetrics().stringWidth(text.substring(0, n)) > width - 15)
            n--;
        return text.substring(0, n) + "\u2026";
    }
}
