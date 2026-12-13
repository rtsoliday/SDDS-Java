package SDDS.java.SDDS3Dplot;

import SDDS.java.SDDS.SDDSFile;
import java.awt.AWTError;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

public final class Plotter {
    private static final String HELP = String.join("\n",
            "Usage: jsdds3dplot [files... | -pipe[=input] | -demo] [options]",
            "  -columns=X,Y,Z[,Color] | -grid=Z[,Color] | -array=Z[,X,Y]",
            "  -matrix=X,pattern[,pattern...] | -pages=X,Parameter,Z  (- for index)",
            "  -mode=auto|surface|points|bars|contour|heatmap|waterfall|wireframe|trajectory",
            "  -interpolate=N  -contours=N  -lighting  -opacity=0..1  -pointSize=N",
            "  -palette=ocean|viridis|inferno|diverging|grey  -colors=RRGGBB,RRGGBB,...",
            "  -background=midnight|white|grey|black  -mesh=off  -axes=off",
            "  -view=azimuth,elevation  -zoom=N  -pan=dx,dy  -accelerate",
            "  -xScale=linear|log  -xRange=low,high  -xLabel=text (also y, z, color)",
            "  -title=text  -annotation=text  -parameters=a,b  -font=name  -fontSize=N",
            "  -page=N  -fixed  -fps=N  -reverse  -loop=off  -refresh=seconds",
            "  -region=xmin,xmax,ymin,ymax  -probe=x,y  -sample=N  -from=N  -stats",
            "  -export=file.sdds  -slice=region|x|y  -config=file  -saveConfig=file  -command",
            "  -output=plot.png|plot.jpg|pages.gif  -size=1200x850  -usage",
            "With no file, the viewer starts with an interactive example.");

    private final List<Path> inputs = new ArrayList<>();
    private Path output, export, preset;
    private final PlotRenderer.View view = new PlotRenderer.View();
    private final PlotOptions options = new PlotOptions(view);
    private boolean pipe, demo, stats, command;
    private String slice = "region";
    private double[] probe;

    public static void main(String[] args) {
        try {
            if (System.getProperty("awt.useSystemAAFontSettings") == null)
                System.setProperty("awt.useSystemAAFontSettings", "on");
            Plotter app = new Plotter();
            if (app.parse(args))
                app.run();
        } catch (Exception | AWTError e) {
            System.err.println("jsdds3dplot: " + message(e));
            System.exit(1);
        }
    }

    static String message(Throwable e) {
        while (e.getCause() != null)
            e = e.getCause();
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    private boolean parse(String[] args) throws IOException {
        boolean literal = false, mapped = false;
        for (String arg : args) {
            if (literal || !arg.startsWith("-")) {
                inputs.add(Path.of(arg));
                continue;
            }
            int eq = arg.indexOf('=');
            String key = (eq < 0 ? arg.substring(1) : arg.substring(1, eq)).toLowerCase(Locale.ROOT);
            String value = eq < 0 ? "on" : arg.substring(eq + 1);
            switch (key) {
            case "-": literal = true; break;
            case "usage": case "help": case "-help":
                System.out.println(HELP);
                return false;
            case "": case "pipe":
                if (eq >= 0 && !value.equalsIgnoreCase("input"))
                    throw new IllegalArgumentException("Use -pipe=input.");
                pipe = true;
                break;
            case "demo": demo = true; break;
            case "stats": stats = true; break;
            case "command": command = true; break;
            case "probe": probe = PlotOptions.tuple(value, 2); break;
            case "config": options.load(Path.of(value)); break;
            case "saveconfig": case "output": case "export":
                if (eq < 0 || value.isBlank())
                    throw new IllegalArgumentException("A file name is required for -" + key + ".");
                if (key.equals("output")) output = Path.of(value);
                else if (key.equals("export")) export = Path.of(value);
                else preset = Path.of(value);
                break;
            case "slice": slice = value.toLowerCase(Locale.ROOT); break;
            default:
                if (List.of("columns", "grid", "matrix", "array", "pages").contains(key)) {
                    if (mapped)
                        throw new IllegalArgumentException("Choose only one layout.");
                    mapped = true;
                }
                options.apply(key, value);
            }
        }
        if (pipe && !inputs.isEmpty() || demo && (pipe || !inputs.isEmpty()))
            throw new IllegalArgumentException("Choose files, -pipe=input or -demo.");
        if (inputs.isEmpty() && !pipe && !demo && batch())
            throw new IllegalArgumentException("Supply files, -pipe=input or -demo.");
        return true;
    }

    private boolean batch() {
        return output != null || export != null || preset != null || stats || command;
    }

    private void run() throws Exception {
        if (batch())
            System.setProperty("java.awt.headless", "true");
        else if (view.accelerated)
            System.setProperty("sun.java2d.opengl", "true");
        if (!batch() && GraphicsEnvironment.isHeadless())
            throw new IOException("No display available. Use -output=plot.png to render an image.");
        PlotSeries series = inputs.isEmpty()
                ? new PlotSeries(pipe ? PlotData.Source.read(null) : example(),
                        pipe ? "Standard input" : "Example   /   Beam intensity", inputs)
                : PlotSeries.open(inputs);
        if (options.page > series.first.file.pageCount())
            throw new IllegalArgumentException("Page is outside the file.");
        if (options.mapping == null)
            options.mapping = series.first.automatic(options.page);
        PlotData.Mapping m = options.mapping;
        series.first.validate(m);
        if (options.page > series.pages(m))
            throw new IllegalArgumentException("Page sweeps combine all pages into one plot.");
        PlotData data = batch() || probe != null ? series.data(m, options.page, view) : null;
        if (probe != null)
            view.probe = Analysis.nearest(data, probe[0], probe[1]);
        if (!batch()) {
            SwingUtilities.invokeAndWait(() -> new PlotWindow(view).showSeries(series, m, options.page));
            return;
        }
        Set<Path> paths = new HashSet<>();
        for (Path path : new Path[] {output, export, preset}) {
            if (path == null)
                continue;
            series.protect(path);
            if (!paths.add(path.toAbsolutePath().normalize()))
                throw new IOException("Use distinct output paths.");
        }
        if (command)
            System.out.println(options.command(series));
        if (stats || export != null) {
            Analysis analysis = new Analysis(data, view.region, view.probe, view.other);
            if (stats)
                System.out.println(analysis.report());
            if (export != null)
                analysis.write(export, slice);
        }
        if (output != null) {
            if (output.toString().toLowerCase(Locale.ROOT).endsWith(".gif"))
                Animation.write(output, series, m, view);
            else
                save(PlotRenderer.render(data, view, series.name, view.width, view.height).image, output, null);
        }
        if (preset != null)
            Files.write(preset, options.entries());
    }

    static void save(BufferedImage image, Path path, Path input) throws IOException {
        String lower = path.toString().toLowerCase(Locale.ROOT);
        String format = lower.endsWith(".png") ? "png" :
                lower.endsWith(".jpeg") || lower.endsWith(".jpg") ? "jpg" : null;
        if (format == null)
            throw new IOException("Use a .png, .jpg or .jpeg file name.");
        if (input != null && Files.exists(path) && Files.isSameFile(path, input))
            throw new IOException("The output would replace the input file.");
        Path dir = Files.createTempDirectory(path.toAbsolutePath().getParent(), ".plot-");
        Path tmp = dir.resolve("image");
        try {
            if (!ImageIO.write(image, format, tmp.toFile()))
                throw new IOException("No writer for " + format + ".");
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
            Files.deleteIfExists(dir);
        }
    }

    /** A small, generated XYZ data set, so the empty launch is also an interactive tutorial. */
    static PlotData.Source example() {
        SDDSFile file = new SDDSFile();
        String[] names = {"x", "y", "Intensity", "Phase"};
        for (String name : names)
            file.defineColumn(name, "double");
        int n = 97;
        double[][] v = new double[names.length][n * n];
        for (int p = 1; p <= 8; p++) {
            double phase = Math.PI * (p - 1) / 4;
            for (int i = 0; i < n * n; i++) {
                double x = v[0][i] = (i / n - 48) / 16.0;
                double y = v[1][i] = (i % n - 48) / 16.0;
                double u = x + .7 - .35 * Math.sin(phase), w = y - .25 * Math.cos(phase);
                double r = u * u + w * w;
                v[2][i] = 80 * Math.exp(-r * 1.25) + 11 * (1 + Math.cos(5 * Math.sqrt(r) - phase))
                        * Math.exp(-r * .18) + 58 * Math.exp(-2 * (x - 1.25) * (x - 1.25) - y * y);
                v[3][i] = Math.atan2(y, x);
            }
            for (int a = 0; a < v.length; a++)
                file.setColumn(a, v[a], p, 1);
        }
        return new PlotData.Source(file);
    }
}
