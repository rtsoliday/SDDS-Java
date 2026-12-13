package SDDS.java.SDDS3Dplot;

import SDDS.java.SDDS.SDDSFile;
import java.nio.file.*;
import java.util.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import static SDDS.java.SDDS3Dplot.PlotTest.*;
import static SDDS.java.SDDS3Dplot.PlotData.*;

final class FeatureTest {
    private static final String ARRAY = "SDDS1\n"
            + "&array name=I, units=mA, type=double, dimensions=2 &end\n"
            + "&array name=xx, units=mm, type=double, dimensions=1 &end\n"
            + "&array name=yy, type=long, dimensions=1 &end\n&data mode=ascii &end\n"
            + "3 3\n0 1 0  1 2 1  0 1 0\n3\n-1 0 1\n3\n2 4 6\n";
    private static final String MATRIX = "SDDS1\n"
            + "&parameter name=Time, units=s, type=double &end\n"
            + "&column name=x, type=long &end\n&column name=A1, type=double &end\n"
            + "&column name=A2, type=double &end\n&data mode=ascii &end\n"
            + "1\n3\n0 1 2\n1 3 4\n2 5 6\n"
            + "4\n3\n0 2 3\n1 4 5\n2 6 7\n";
    private static final String XYZ = "SDDS1\n&column name=x, type=double &end\n"
            + "&column name=y, type=float &end\n&column name=z, type=double &end\n"
            + "&data mode=ascii &end\n3\n0 0 1\n1 0 2\n1 1 3\n";

    private static void near(String message, double expected, double actual) {
        check(message + " got " + actual, Math.abs(actual - expected) < 1e-10);
    }

    private static void invalid(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Expected invalid input to fail");
        } catch (IllegalArgumentException e) {
            check("diagnostic", e.getMessage() != null);
        }
    }

    private static void measurements(Path work) throws Exception {
        Source source = source(ARRAY);
        check("auto array", source.automatic(1).kind.equals("array"));
        PlotData d = source.data(Layouts.parse("array","I,xx,yy"), 1);
        check("axis units", d.labels[0].equals("xx (mm)") && d.labels[2].equals("I (mA)"));
        check("array coordinate order", d.values[0][3] == 0 && d.values[1][3] == 2);
        invalid(() -> source.data(Layouts.parse("array","I,xx,missing"), 1));
        Analysis a = new Analysis(d, null, -1, 0);
        check("default peak", a.selected == 4 && a.count == 9 && a.report().contains("XYZ distance"));
        near("mean", 2.0 / 3, a.mean);
        near("sigma", 2.0 / 3, a.sigma);
        near("RMS", Math.sqrt(8.0 / 9), a.rms);
        near("centroid x", 0, a.centerX);
        near("centroid y", 4, a.centerY);
        near("width x", Math.sqrt(1.0 / 3), a.widthX);
        near("width y", Math.sqrt(4.0 / 3), a.widthY);
        near("FWHM x", 2, a.fwhm(0));
        near("FWHM y", 4, a.fwhm(1));
        check("nearest sample", Analysis.nearest(d, .01, 4.1) == 4);
        check("x profile order", Arrays.equals(a.horizontal, new int[]{1,4,7}));
        check("y profile order", Arrays.equals(a.vertical, new int[]{3,4,5}));
        invalid(() -> new Analysis(d, new double[]{40,50,1,10}, -1, -1));
        invalid(() -> new Analysis(d, null, d.size, -1));
        Analysis crop = new Analysis(d, new double[]{0,1,4,6}, -1, -1);
        check("region", crop.count == 4 && crop.mean == 1);
        for (String part : List.of("region", "x", "y")) {
            Path path = work.resolve("selected-" + part + ".sdds");
            (part.equals("region") ? crop : a).write(path, part);
            SDDSFile saved = new SDDSFile(path.toString());
            check("read exported " + part, saved.readFile());
            check("export count", saved.getRowCount(1) == (part.equals("region") ? 4 : 3));
            check("export units", "mm".equals(saved.getColumnUnits(1)) && "mA".equals(saved.getColumnUnits(3)));
            check("selected sample index", ((Number) saved.getColumnValues(0, 1, false)[0]).intValue()
                    == (part.equals("region") ? 5 : part.equals("x") ? 2 : 4));
        }
    }

    private static void formats() {
        Source source = source(MATRIX);
        Mapping matrix = Layouts.parse("matrix", "x,A*");
        PlotData d = source.data(matrix, 2);
        check("matrix order", d.nx == 3 && d.ny == 2 && Arrays.equals(d.values[2], new double[]{2,3,4,5,6,7}));
        check("matrix explicit", source.data(Layouts.parse("matrix", "x,A2,A1"), 1).values[2][0] == 2);
        invalid(() -> source.data(Layouts.parse("matrix", "x,Z*"), 1));
        Mapping pages = Layouts.parse("pages", "x,Time,A1");
        PlotData p = source.data(pages, 1);
        check("stack pages", p.nx == 3 && p.ny == 2 && p.pages == 1);
        check("page values", Arrays.equals(p.values[2], new double[]{1,2,3,4,5,6}));
        check("parameter scale", p.labels[1].equals("Time (s)") && p.values[1][5] == 4);
        invalid(() -> source(MATRIX.replace("2 6 7", "3 6 7")).data(pages, 1));
        PlotData scattered = source(XYZ).data(Layouts.parse("columns", "x,y,z"), 1);
        check("points first", !scattered.surface());
        PlotData grid = Layouts.interpolate(scattered, 3);
        check("interpolation flag", grid.estimated && grid.nx == 3 && grid.ny == 3);
        near("preserve measured point", 3, grid.values[2][8]);
        near("IDW center", 2, grid.values[2][4]);
        invalid(() -> Layouts.interpolate(scattered, 1));
        PlotRenderer.View view = new PlotRenderer.View();
        PlotSeries series = new PlotSeries(source, "scan", List.of());
        view.fixed = true;
        view.parameters = "Time";
        PlotData first = series.data(matrix, 1, view);
        PlotData second = series.data(matrix, 2, view);
        check("fixed scales", first.shared[2].high == 7 && second.shared[2].low == 1);
        check("parameter text", first.parameters.contains("Time = 1") && first.parameters.endsWith("s"));
        view.fixed = false;
        check("per-page scales", series.data(matrix, 1, view).shared[2].high == 6);
    }

    private static void modes() {
        Source s = source(ARRAY);
        PlotData d = s.data(s.automatic(1), 1);
        java.util.Set<Integer> sceneHashes = new HashSet<>();
        for (PlotRenderer.Mode mode : PlotRenderer.Mode.values()) {
            PlotRenderer.View v = new PlotRenderer.View();
            v.mode = mode;
            PlotRenderer.Frame frame = PlotRenderer.render(d, v, "test", 650, 440);
            int samples = 0;
            for (int y = 0; y < 440; y++)
                for (int x = 0; x < 650; x++)
                    if (frame.pick(x, y) >= 0 && frame.pick(x, y) < 9)
                        samples++;
            check(mode + " draws pickable data", samples >= 9);
            if (mode != PlotRenderer.Mode.Auto)
                sceneHashes.add(Arrays.hashCode(frame.image.getRGB(100, 74, 410, 300, null, 0, 410)));
        }
        check("separate render paths", sceneHashes.size() == PlotRenderer.Mode.values().length - 1);
        PlotOptions o = new PlotOptions(new PlotRenderer.View());
        o.apply("colors", "002244,ffeeaa");
        o.apply("xscale", "log");
        o.apply("xrange", "-1,5");
        invalid(() -> PlotRenderer.render(d, o.v, "test", 650, 440));
        invalid(() -> o.apply("colors","123,abc"));
        invalid(() -> o.apply("opacity","1.1"));
        invalid(() -> o.apply("fps","0"));
        invalid(() -> o.apply("region","2,1,0,1"));
    }

    static void runAll(Path work) throws Exception {
        measurements(work);
        formats();
        modes();
        Path file = work.resolve("matrix.sdds");
        Files.writeString(file, MATRIX);
        Path second = work.resolve("second.sdds");
        Files.writeString(second, MATRIX.replace("1 3 4", "1 18 4"));
        PlotSeries pair = PlotSeries.open(List.of(file, second));
        PlotData both = pair.data(Layouts.parse("matrix", "x,A*"), 1, new PlotRenderer.View());
        check("shared multi-file range", both.shared[2].high == 18 && both.overlays.size() == 1);
        Path config = work.resolve("example.plot"), png = work.resolve("saved.png"), again = work.resolve("again.png");
        String report = PlotTest.run(work, null, true, file.toString(), second.toString(), "-matrix=x,A*",
                "-mode=surface", "-title=Test 'one'", "-parameters=Time", "-lighting", "-opacity=0.6",
                "-colors=3366bb,449933,ffcc44", "-contours=4", "-size=600x480", "-colorScale=log",
                "-output=" + png, "-saveConfig=" + config, "-command", "-stats");
        check("command quoting", report.contains("Test '\\''one'\\''") && report.contains("Count  6"));
        PlotTest.run(work, null, true, file.toString(), second.toString(), "-config=" + config, "-output=" + again);
        check("preset reproduces image", Arrays.equals(Files.readAllBytes(png), Files.readAllBytes(again)));
        PlotTest.run(work, null, false, file.toString(), second.toString(), "-export=" + second);
        check("protected comparison input", Files.readString(second).startsWith("SDDS1"));
        Path gif = work.resolve("reverse.gif");
        PlotTest.run(work, null, true, file.toString(), "-matrix=x,A*", "-mode=heatmap", "-size=600x480",
                "-output=" + gif, "-reverse", "-fps=4", "-fixed");
        try (ImageInputStream in = ImageIO.createImageInputStream(gif.toFile())) {
            ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
            reader.setInput(in);
            check("one GIF frame per page", reader.getNumImages(true) == 2);
            check("GIF dimensions", reader.read(1).getHeight() == 480);
            javax.imageio.metadata.IIOMetadata meta = reader.getImageMetadata(0);
            javax.imageio.metadata.IIOMetadataNode root = (javax.imageio.metadata.IIOMetadataNode)
                    meta.getAsTree(meta.getNativeMetadataFormatName());
            check("GIF frame delay", root.getElementsByTagName("GraphicControlExtension").item(0)
                    .getAttributes().getNamedItem("delayTime").getNodeValue().equals("25"));
            check("GIF repeat", root.getElementsByTagName("ApplicationExtension").getLength() > 0);
            reader.dispose();
        }
    }
}
