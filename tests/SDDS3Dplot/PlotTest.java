package SDDS.java.SDDS3Dplot;

import SDDS.java.SDDS.SDDSFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import javax.imageio.ImageIO;

public final class PlotTest {
    private static int passed;
    private static final String GRID = "SDDS1\n"
            + "&parameter name=Variable1Name, type=string, fixed_value=theta &end\n"
            + "&parameter name=Variable2Name, type=string, fixed_value=h &end\n"
            + "&parameter name=thetaDimension, type=long, fixed_value=2 &end\n"
            + "&parameter name=thetaMinimum, units=mrad, type=double &end\n"
            + "&parameter name=thetaInterval, type=double, fixed_value=0.5 &end\n"
            + "&parameter name=hDimension, type=long, fixed_value=3 &end\n"
            + "&parameter name=hMinimum, type=double, fixed_value=8 &end\n"
            + "&parameter name=hInterval, type=double, fixed_value=-2 &end\n"
            + "&column name=label, type=string &end\n"
            + "&column name=height, type=double, units=mm &end\n"
            + "&column name=heat, type=long &end\n"
            + "&column name=time, type=double &end\n"
            + "&data mode=ascii &end\n"
            + "1\n6\nA 1 5 0\nB 2 4 1\nC 3 3 2\nD 4 2 3\nE 5 1 4\nF 6 0 5\n"
            + "4\n6\nA 7 5 0\nB 8 4 1\nC 9 3 2\nD 10 2 3\nE 11 1 4\nF 12 0 5\n";
    private static final String XYZ = "SDDS1\n&column name=x, type=double &end\n"
            + "&column name=y, type=float &end\n&column name=z, type=double &end\n&data mode=ascii &end\n";

    static void check(String message, boolean ok) {
        if (!ok)
            throw new AssertionError(message);
        passed++;
    }

    static PlotData.Source source(String text) {
        SDDSFile file = new SDDSFile(new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII)));
        check("read " + file.getErrors(), file.readFile());
        return new PlotData.Source(file);
    }

    static PlotData.Source grid() {
        return source(GRID);
    }

    private static void rejects(String message, Runnable test) {
        try {
            test.run();
            throw new AssertionError("Expected error containing " + message);
        } catch (IllegalArgumentException e) {
            check(e.getMessage(), e.getMessage().contains(message));
        }
    }

    private static void data() {
        PlotData.Source s = grid();
        PlotData.Mapping m = s.defaults(true, 1);
        PlotData p = s.data(m, 1);
        check("ignore text", m.z.equals("height"));
        check("shape", p.nx == 2 && p.ny == 3 && p.pages == 2);
        check("units", p.labels[0].equals("theta (mrad)") && p.labels[2].equals("height (mm)"));
        check("x slow", Arrays.equals(p.values[0], new double[] {1, 1, 1, 1.5, 1.5, 1.5}));
        check("y fast", Arrays.equals(p.values[1], new double[] {8, 6, 4, 8, 6, 4}));
        check("color follows z", p.values[2] == p.values[3]);
        PlotData q = s.data(new PlotData.Mapping(null, null, "height", "heat"), 2);
        check("new page", q.values[0][3] == 4.5 && q.values[2][5] == 12 && q.values[3][5] == 0);
        check("force XYZ", !s.data(s.defaults(false, 1), 1).surface());
        rejects("Page", () -> s.data(m, 0));
        rejects("Page", () -> s.data(m, 3));
        rejects("numeric column", () -> s.data(new PlotData.Mapping(null, null, "label", null), 1));
        rejects("does not match", () -> source(GRID.replace("fixed_value=3", "fixed_value=4")).data(m, 1));
        rejects("hMinimum", () -> source(GRID.replace("hMinimum", "hOther")).data(m, 1));
        rejects("positive integer", () -> source(GRID.replace("fixed_value=3", "fixed_value=-1")).data(m, 1));
        PlotData.Source indexed = source("SDDS1\n&parameter name=NumberOfRows,type=long,fixed_value=2 &end\n"
                + "&parameter name=NumberOfColumns,type=long,fixed_value=2 &end\n"
                + "&column name=f,type=long &end\n&data mode=ascii &end\n4\n1\n2\n3\n4\n");
        PlotData idx = indexed.data(indexed.defaults(true, 1), 1);
        check("indexed grid", idx.surface() && idx.values[0][2] == 1 && idx.values[1][2] == 0);
        PlotData.Source regular = source(XYZ + "4\n1 2 10\n-0 1 20\n0 2 30\n1 1 40\n");
        PlotData.Mapping xyz = regular.defaults(false, 1);
        p = regular.data(xyz, 1);
        check("unordered grid", p.surface() && p.row(0, 0) == 1 && p.row(1, 1) == 0);
        p = source(XYZ + "4\n1 2 10\n0 1 20\n0 1 30\n1 1 40\n").data(xyz, 1);
        check("duplicates", !p.surface());
        p = source(XYZ + "3\n0 0 NaN\n1 1 2\n2 2 2\n").data(xyz, 1);
        check("ignore non-finite", p.ranges[0].low == 1 && p.ranges[2].fraction(2) == .5);
        rejects("No finite", () -> source(XYZ + "1\n0 0 NaN\n").data(xyz, 1));
        PlotData.Source six = source(XYZ.replace("SDDS1", "SDDS6\n&column name=state, type=enum, "
                + "enum_values=\"0:OFF,1:ON\" &end") + "2\n0 1 2 3\n1 4 5 6\n");
        check("SDDS6 enum skipped", six.columns.equals(Arrays.asList("x", "y", "z")));
        check("SDDS6 numeric columns", six.data(xyz, 1).values[2][1] == 6);
        PlotData.Range narrow = new PlotData.Range(6000.01, 6000.02);
        check("distinct labels", !PlotRenderer.tick(narrow, 0).equals(PlotRenderer.tick(narrow, .25)));
        check("wide range", new PlotData.Range(-Double.MAX_VALUE, Double.MAX_VALUE).fraction(0) == .5);
    }

    private static void render() {
        PlotData.Source s = grid();
        PlotData p = s.data(s.defaults(true, 1), 1);
        PlotRenderer.View v = new PlotRenderer.View();
        v.elevation = 90;
        v.azimuth = 0;
        PlotRenderer.Frame frame = PlotRenderer.render(p, v, "test", 800, 600);
        check("inside surface", frame.pick(380, 300) >= 0);
        check("outside surface", frame.pick(-1, 0) < 0 && frame.pick(1, 10) < 0);
        check("y orientation", frame.pick(220, 135) == 0 && frame.pick(540, 465) == 5);
        v.mode = PlotRenderer.Mode.Points;
        frame = PlotRenderer.render(p, v, "test", 800, 600);
        check("points leave gaps", frame.pick(380, 300) == -1);
        PlotData.Source stack = source(XYZ + "2\n1 0 4\n1 0 -4\n");
        PlotData points = stack.data(stack.defaults(false, 1), 1);
        frame = PlotRenderer.render(points, v, "test", 800, 600);
        check("nearest point", frame.pick(383, 306) == 0);
        v.elevation = -90;
        frame = PlotRenderer.render(points, v, "test", 800, 600);
        check("opposite view", frame.pick(383, 306) == 1);
        v.mode = PlotRenderer.Mode.Surface;
        rejects("complete rectangular", () -> PlotRenderer.render(points, v, "test", 800, 600));
    }

    static String run(Path work, byte[] input, boolean success, String... args) throws Exception {
        return run(work, input, success, false, args);
    }

    static String run(Path work, byte[] input, boolean success, boolean noDisplay, String... args) throws Exception {
        List<String> cmd = new ArrayList<>(Arrays.asList(Path.of(System.getProperty("java.home"),
                "bin", "java").toString(), "-jar", System.getProperty("plot.jar")));
        // macOS uses Cocoa, so unsetting DISPLAY cannot simulate a missing display.
        if (noDisplay && System.getProperty("os.name", "").startsWith("Mac"))
            cmd.add(1, "-Djava.awt.headless=true");
        cmd.addAll(Arrays.asList(args));
        ProcessBuilder builder = new ProcessBuilder(cmd);
        builder.environment().remove("DISPLAY");
        if (success && Arrays.stream(args).anyMatch(s -> s.startsWith("-output=")))
            builder.environment().put("DISPLAY", ":98765");
        Path log = work.resolve("cli.log");
        Process child = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try (OutputStream stream = child.getOutputStream()) {
            if (input != null)
                stream.write(input);
        }
        if (!child.waitFor(25, java.util.concurrent.TimeUnit.SECONDS)) {
            child.destroyForcibly();
            throw new AssertionError("Timed out " + cmd);
        }
        String output = Files.readString(log);
        check(cmd + " " + output, success == (child.exitValue() == 0));
        return output;
    }

    private static void cli() throws Exception {
        Path work = Path.of(System.getProperty("plot.work"));
        Files.createDirectories(work);
        Path gz = work.resolve("grid file.sdds.gz"), png = work.resolve("grid.png"), jpg = work.resolve("xyz.jpg");
        byte[] bytes = GRID.getBytes(StandardCharsets.US_ASCII);
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(gz))) {
            out.write(bytes);
        }
        check("help", run(work, null, true, "-usage").contains("-pipe"));
        run(work, null, true, gz.toString(), "-grid=height,heat", "-page=2", "-size=720x480", "-output=" + png);
        check("PNG", ImageIO.read(png.toFile()).getWidth() == 720);
        run(work, bytes, true, "-pipe=input", "-columns=time,heat,height", "-mode=points",
                "-background=white", "-output=" + jpg);
        check("JPEG", ImageIO.read(jpg.toFile()).getHeight() == 850);
        run(work, bytes, true, "-pipe", "-output=" + png);
        run(work, null, false, "-pipe", gz.toString());
        run(work, null, false, "-unknown");
        run(work, null, false, gz.toString(), "-page=5", "-output=" + png);
        run(work, null, false, gz.toString(), "-output=" + work.resolve("x.pdf"));
        run(work, null, false, gz.toString(), "-columns=label,time,heat", "-output=" + png);
        run(work, null, false, gz.toString(), "-output=" + png, "-size=999999x999999");
        check("no display", run(work, null, false, true, gz.toString()).contains("display"));
        Files.write(png, bytes);
        run(work, null, false, png.toString(), "-output=" + png);
        check("preserve input", Arrays.equals(bytes, Files.readAllBytes(png)));
    }

    public static void main(String[] args) throws Exception {
        data();
        render();
        cli();
        FeatureTest.runAll(Path.of(System.getProperty("plot.work")));
        System.out.println("jsdds3dplot: " + passed + " passed");
    }
}
