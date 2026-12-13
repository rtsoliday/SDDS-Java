package SDDS.java.SDDS3Dplot;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static SDDS.java.SDDS3Dplot.PlotRenderer.*;

/** Shared parser for command lines and plain-text plot presets. Presets never specify files to write. */
final class PlotOptions {
    final View v;
    PlotData.Mapping mapping;
    int page = 1;

    PlotOptions(View view) {
        v = view;
    }

    private static double number(String raw, double min, double max) {
        double n = Double.parseDouble(raw);
        if (!(n >= min && n <= max))
            throw new IllegalArgumentException("Expected " + min + " through " + max + ", got " + raw + ".");
        return n;
    }

    private static int count(String raw, int min, int max) {
        int n = Integer.parseInt(raw);
        if (n < min || n > max)
            throw new IllegalArgumentException("Expected an integer from " + min + " to " + max + ".");
        return n;
    }

    static double[] tuple(String raw, int length) {
        String[] f = raw.split(",", -1);
        if (f.length != length)
            throw new IllegalArgumentException("Expected " + length + " comma-separated numbers.");
        double[] values = new double[length];
        for (int i = 0; i < length; i++)
            values[i] = number(f[i], -Double.MAX_VALUE, Double.MAX_VALUE);
        return values;
    }

    private static boolean flag(String s) {
        if ("true".equalsIgnoreCase(s) || "on".equalsIgnoreCase(s))
            return true;
        if ("false".equalsIgnoreCase(s) || "off".equalsIgnoreCase(s))
            return false;
        throw new IllegalArgumentException("Use on or off.");
    }

    private static <T extends Enum<T>> T choice(T[] options, String value) {
        for (T t : options)
            if (t.name().equalsIgnoreCase(value))
                return t;
        throw new IllegalArgumentException("Choose from " + Arrays.toString(options) + ".");
    }

    static int[] colors(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length < 2 || parts.length > 32)
            throw new IllegalArgumentException("Provide 2 to 32 colors formatted RRGGBB.");
        int[] rgb = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].matches("#?[a-fA-F0-9]{6}"))
                throw new IllegalArgumentException("Use six hex digits per color.");
            rgb[i] = Integer.parseInt(parts[i].replace("#", ""), 16);
        }
        return rgb;
    }

    static String colors(int[] stops) {
        StringJoiner result = new StringJoiner(",");
        if (stops != null)
            for (int stop : stops)
                result.add(String.format(Locale.ROOT, "%06x", stop));
        return result.toString();
    }

    private static final String[] AXES = {"x","y","z","color"};

    void apply(String key, String value) {
        key = key.toLowerCase(Locale.ROOT);
        for (int a = 0; a < 4; a++) {
            if (key.equals(AXES[a] + "range")) {
                double[] pair = tuple(value, 2);
                if (pair[0] >= pair[1])
                    throw new IllegalArgumentException("Minimum must be below maximum.");
                v.limits[a] = new PlotData.Range(pair[0], pair[1]);
                return;
            }
            if (key.equals(AXES[a] + "scale")) {
                if (!value.equalsIgnoreCase("linear") && !value.equalsIgnoreCase("log"))
                    throw new IllegalArgumentException("Choose linear or log.");
                v.log[a] = value.equalsIgnoreCase("log");
                return;
            }
            if (key.equals(AXES[a] + "label")) {
                v.labels[a] = value;
                return;
            }
        }
        switch (key) {
        case "array": case "matrix": case "pages": case "grid": case "columns":
            mapping = Layouts.parse(key, value);
            break;
        case "mode": v.mode = choice(Mode.values(), value); break;
        case "palette":
            v.palette = choice(Palette.values(), value);
            v.custom = null;
            break;
        case "colors": v.custom = colors(value); break;
        case "background": v.background = choice(Background.values(), value); break;
        case "page": page = count(value, 1, Integer.MAX_VALUE); break;
        case "pointsize": v.pointSize = count(value, 1, 30); break;
        case "contours": v.contours = count(value, 0, 256); break;
        case "interpolate": v.interpolate = count(value, 2, 512); break;
        case "refresh": v.refresh = count(value, 0, 86400); break;
        case "delay": v.delay = count(value, 40, 60000); break;
        case "fps": v.delay = (int) Math.round(1000 / number(value, 1.0 / 60, 25)); break;
        case "reverse": v.reverse = flag(value); break;
        case "loop": v.loop = flag(value); break;
        case "fixed": v.fixed = flag(value); break;
        case "lighting": v.lighting = flag(value); break;
        case "axes": v.axes = flag(value); break;
        case "mesh": v.mesh = flag(value); break;
        case "accelerate": v.accelerated = flag(value); break;
        case "opacity": v.opacity = number(value, 0, 1); break;
        case "title": v.title = value; break;
        case "annotation": v.annotation = value; break;
        case "parameters": v.parameters = value; break;
        case "font": v.fontName = value; break;
        case "fontsize": v.fontSize = count(value, 8, 72); break;
        case "zoom": v.zoom = number(value, .15, 8); break;
        case "view": {
            double[] pair = tuple(value, 2);
            v.azimuth = pair[0];
            v.elevation = number(Double.toString(pair[1]), -90, 90);
            break;
        }
        case "pan": {
            double[] pair = tuple(value, 2);
            v.dx = pair[0];
            v.dy = pair[1];
            break;
        }
        case "size": {
            String[] dims = value.toLowerCase(Locale.ROOT).split("x", -1);
            if (dims.length != 2)
                throw new IllegalArgumentException("Expected -size=WIDTHxHEIGHT.");
            v.width = count(dims[0], 480, 16000);
            v.height = count(dims[1], 360, 16000);
            if ((long) v.width * v.height > 20000000)
                throw new IllegalArgumentException("Choose at most 20 million pixels.");
            break;
        }
        case "region":
            v.region = tuple(value, 4);
            if (v.region[0] > v.region[1] || v.region[2] > v.region[3])
                throw new IllegalArgumentException("Use xmin,xmax,ymin,ymax in increasing order.");
            break;
        case "sample": v.probe = count(value, 1, Integer.MAX_VALUE) - 1; break;
        case "from": v.other = count(value, 1, Integer.MAX_VALUE) - 1; break;
        default: throw new IllegalArgumentException("Unknown option -" + key + ". Run jsdds3dplot -usage.");
        }
    }

    void load(Path path) throws IOException {
        for (String line : Files.readAllLines(path)) {
            if (line.isBlank() || line.startsWith("#"))
                continue;
            int eq = line.indexOf('=');
            if (eq < 1)
                throw new IllegalArgumentException("Expected a key=value preset entry.");
            apply(line.substring(0, eq), line.substring(eq + 1));
        }
    }

    List<String> entries() {
        List<String> a = new ArrayList<>();
        if (mapping != null)
            a.add(mapping.kind + "=" + Layouts.describe(mapping));
        a.add("page=" + page);
        a.add("mode=" + v.mode);
        a.add("view=" + v.azimuth + "," + v.elevation);
        a.add("size=" + v.width + "x" + v.height);
        a.add(v.custom == null ? "palette=" + v.palette : "colors=" + colors(v.custom));
        a.add("background=" + v.background);
        if (v.zoom != 1) a.add("zoom=" + v.zoom);
        if (v.dx != 0 || v.dy != 0) a.add("pan=" + v.dx + "," + v.dy);
        if (!v.mesh) a.add("mesh=off");
        if (!v.axes) a.add("axes=off");
        if (v.fixed) a.add("fixed=on");
        if (v.lighting) a.add("lighting=on");
        if (v.accelerated) a.add("accelerate=on");
        if (v.reverse) a.add("reverse=on");
        if (!v.loop) a.add("loop=off");
        if (v.refresh > 0) a.add("refresh=" + v.refresh);
        if (v.delay != 500) a.add("delay=" + v.delay);
        if (v.pointSize != 5) a.add("pointSize=" + v.pointSize);
        if (v.contours > 0) a.add("contours=" + v.contours);
        if (v.interpolate > 0) a.add("interpolate=" + v.interpolate);
        if (v.opacity != 1) a.add("opacity=" + v.opacity);
        if (!v.title.isEmpty()) a.add("title=" + v.title);
        if (!v.annotation.isEmpty()) a.add("annotation=" + v.annotation);
        if (!v.parameters.isEmpty()) a.add("parameters=" + v.parameters);
        if (!v.fontName.equals("SansSerif")) a.add("font=" + v.fontName);
        if (v.fontSize > 0) a.add("fontSize=" + v.fontSize);
        if (v.probe >= 0) a.add("sample=" + (v.probe + 1));
        if (v.other >= 0) a.add("from=" + (v.other + 1));
        if (v.region != null)
            a.add("region=" + v.region[0] + "," + v.region[1] + "," + v.region[2] + "," + v.region[3]);
        for (int i = 0; i < 4; i++) {
            if (v.limits[i] != null) a.add(AXES[i] + "Range=" + v.limits[i].low + "," + v.limits[i].high);
            if (v.log[i]) a.add(AXES[i] + "Scale=log");
            if (!v.labels[i].isEmpty()) a.add(AXES[i] + "Label=" + v.labels[i]);
        }
        return a;
    }

    String command(PlotSeries series) {
        StringJoiner command = new StringJoiner(" ", "jsdds3dplot ", "");
        for (String entry : entries())
            command.add(quote("-" + entry));
        if (series.paths.isEmpty())
            command.add(series.name.equals("Standard input") ? "-pipe=input" : "-demo");
        else
            for (Path path : series.paths)
                command.add(quote(path.toAbsolutePath().toString()));
        return command.toString();
    }

    private static String quote(String value) {
        return value.matches("[a-zA-Z0-9=.,_+:/-]+") ? value : "'" + value.replace("'", "'\\''") + "'";
    }
}
