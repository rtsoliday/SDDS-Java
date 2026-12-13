package SDDS.java.SDDS3Dplot;

import SDDS.java.SDDS.SDDSFile;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;

/** Statistics of the first data set, independent of camera position and graph clipping. */
final class Analysis {
    final PlotData d;
    final double[] region;
    final int selected, other;
    final int[] horizontal, vertical;
    int count;
    double mean, rms, sigma, min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
    double centerX, centerY, widthX, widthY;

    static boolean inside(PlotData d, double[] r, int i) {
        return d.finite(i) && (r == null || (d.values[0][i] >= r[0] && d.values[0][i] <= r[1]
                && d.values[1][i] >= r[2] && d.values[1][i] <= r[3]));
    }

    static int nearest(PlotData d, double x, double y) {
        int best = -1;
        double min = Double.POSITIVE_INFINITY;
        for (int i = 0; i < d.size; i++) {
            if (!d.finite(i))
                continue;
            double dx = d.ranges[0].fraction(d.values[0][i]) - d.ranges[0].fraction(x);
            double dy = d.ranges[1].fraction(d.values[1][i]) - d.ranges[1].fraction(y);
            double distance = dx * dx + dy * dy;
            if (best == -1 || distance < min) {
                best = i;
                min = distance;
            }
        }
        return best;
    }

    Analysis(PlotData data, double[] region, int row, int other) {
        d = data;
        this.region = region;
        this.other = other;
        double variance = 0, sx = 0, sy = 0, mass = 0;
        int peak = -1;
        for (int i = 0; i < d.size; i++) {
            if (!inside(d, region, i))
                continue;
            double x = d.values[0][i], y = d.values[1][i], z = d.values[2][i];
            if (z > max) {
                max = z;
                peak = i;
            }
            min = Math.min(min, z);
            double diff = z - mean;
            mean += diff / ++count;
            variance += diff * (z - mean);
            // Beam moments treat positive intensity as sample weight.
            if (z > 0) {
                mass += z;
                double dx = x - centerX, dy = y - centerY;
                centerX += dx * (z / mass);
                centerY += dy * (z / mass);
                sx += z * dx * (x - centerX);
                sy += z * dy * (y - centerY);
            }
        }
        if (count == 0)
            throw new IllegalArgumentException("No finite samples in the selection.");
        sigma = Math.sqrt(Math.max(0, variance / count));
        rms = Math.hypot(mean, sigma);
        if (mass == 0)
            centerX = centerY = Double.NaN;
        widthX = Math.sqrt(Math.max(0, sx / mass));
        widthY = Math.sqrt(Math.max(0, sy / mass));
        selected = row < 0 ? peak : row;
        if (selected >= d.size || !d.finite(selected) || other >= d.size || (other >= 0 && !d.finite(other)))
            throw new IllegalArgumentException("Probe row is absent or nonfinite.");
        horizontal = profile(0);
        vertical = profile(1);
    }

    private int[] profile(int axis) {
        double[] along = d.values[axis], across = d.values[1 - axis];
        return IntStream.range(0, d.size).filter(i -> across[i] == across[selected] && inside(d, region, i))
                .boxed().sorted(Comparator.comparingDouble(i -> along[i])).mapToInt(i -> i).toArray();
    }

    private double crossing(int[] rows, int axis, int peak, int step, double half) {
        for (int j = peak + step; j >= 0 && j < rows.length; j += step) {
            int a = rows[j - step], b = rows[j];
            double high = d.values[2][a], low = d.values[2][b];
            if (low <= half)
                return d.values[axis][a] + (d.values[axis][b] - d.values[axis][a]) * (high - half) / (high - low);
        }
        return Double.NaN;
    }

    double fwhm(int axis) {
        int[] rows = axis == 0 ? horizontal : vertical;
        if (rows.length < 3)
            return Double.NaN;
        int peak = 0;
        for (int i = 1; i < rows.length; i++)
            if (d.values[2][rows[i]] > d.values[2][rows[peak]])
                peak = i;
        double half = d.values[2][rows[peak]] / 2;
        if (half <= 0)
            return Double.NaN;
        return crossing(rows, axis, peak, 1, half) - crossing(rows, axis, peak, -1, half);
    }

    static String fmt(double x) {
        if (!Double.isFinite(x))
            return "n/a";
        return String.format(Locale.ROOT, "%.7g", x);
    }

    String report() {
        StringBuilder s = new StringBuilder();
        s.append(d.estimated ? "Interpolated sample " : "Sample ").append(selected + 1).append("\n");
        for (int a = 0; a < (d.values[2] == d.values[3] ? 3 : 4); a++)
            s.append(d.labels[a]).append(" = ").append(d.values[a][selected]).append("\n");
        if (other >= 0) {
            double length = 0;
            s.append("\nFrom sample ").append(other + 1).append("\n");
            for (int a = 0; a < 3; a++) {
                double delta = d.values[a][selected] - d.values[a][other];
                length = Math.hypot(length, delta);
                s.append("d").append("XYZ".charAt(a)).append("  ").append(fmt(delta)).append("\n");
            }
            s.append("XYZ distance (raw units)  ").append(fmt(length)).append("\n");
        }
        s.append("\n").append(region == null ? "All samples" : "Region " + Arrays.toString(region));
        s.append("\nCount  ").append(count).append("\nMin  ").append(fmt(min)).append("   Max  ").append(fmt(max));
        s.append("\nMean  ").append(fmt(mean)).append("\nRMS  ").append(fmt(rms));
        s.append("\nStandard deviation  ").append(fmt(sigma));
        s.append("\n\nPositive Z weights\nCentroid X  ").append(fmt(centerX)).append("   Y  ").append(fmt(centerY));
        s.append("\nRMS width X  ").append(fmt(widthX)).append("   Y  ").append(fmt(widthY));
        s.append("\nProfile FWHM X  ").append(fmt(fwhm(0))).append("   Y  ").append(fmt(fwhm(1)));
        return s.toString();
    }

    void write(Path target, String part) throws IOException {
        int[] rows;
        switch (part) {
        case "x": rows = horizontal; break;
        case "y": rows = vertical; break;
        case "region": rows = IntStream.range(0, d.size).filter(i -> inside(d, region, i)).toArray(); break;
        default: throw new IllegalArgumentException("Choose region, x or y for -slice.");
        }
        if (rows.length == 0)
            throw new IOException("No samples in this profile.");
        Path tmp = Files.createTempDirectory(target.toAbsolutePath().getParent(), ".selection-");
        Path file = tmp.resolve("selection" + suffix(target));
        try {
            SDDSFile out = new SDDSFile(file.toString(), true);
            out.defineColumn("Sample", "long");
            for (int a = 0; a < 4; a++) {
                String label = d.labels[a];
                int split = label.lastIndexOf(" (");
                String units = split > 0 && label.endsWith(")") ? label.substring(split + 2, label.length() - 1) : null;
                out.defineColumn(new String[] {"X","Y","Z","Color"}[a], null, units, label, null, 2, 0);
            }
            out.defineParameter("SourcePage", "long");
            out.defineParameter("Interpolated", "long");
            out.setParameter(0, new int[] {d.page}, 1);
            out.setParameter(1, new int[] {d.estimated ? 1 : 0}, 1);
            out.setColumn(0, Arrays.stream(rows).map(i -> i + 1).toArray(), 1, 1);
            for (int a = 0; a < 4; a++) {
                double[] values = d.values[a];
                if (!out.setColumn(a + 1, Arrays.stream(rows).mapToDouble(i -> values[i]).toArray(), 1, 1))
                    throw new IOException(out.getErrors());
            }
            if (!out.writeFile())
                throw new IOException(out.getErrors());
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(tmp);
        }
    }

    private static String suffix(Path path) {
        for (String suffix : new String[]{".gz", ".xz", ".lzma"})
            if (path.toString().endsWith(suffix))
                return suffix;
        return ".sdds";
    }
}
