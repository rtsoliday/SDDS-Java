package SDDS.java.SDDS3Dplot;

import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class PlotGuiTest {
    private static PlotWindow window;
    private static PlotCanvas canvas;

    private static Component find(Container root, String name) {
        for (Component c : root.getComponents()) {
            if (c instanceof JButton && name.equals(((JButton) c).getText()))
                return c;
            if (c instanceof JLabel && name.equals(((JLabel) c).getText()))
                return ((JLabel) c).getLabelFor();
            if (c instanceof Container) {
                Component child = find((Container) c, name);
                if (child != null)
                    return child;
            }
        }
        return null;
    }

    private static void await(String action, BooleanSupplier condition) throws Exception {
        AtomicBoolean done = new AtomicBoolean();
        for (int i = 0; i < 200; i++) {
            SwingUtilities.invokeAndWait(() -> done.set(canvas.ready() && condition.getAsBoolean()));
            if (done.get())
                return;
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for " + action);
    }

    private static void click(String name) {
        ((JButton) find(window, name)).doClick();
    }

    private static void select(String name, Object item) {
        ((JComboBox<?>) find(window, name)).setSelectedItem(item);
    }

    private static void shot(String path) throws Exception {
        Robot robot = new Robot();
        robot.waitForIdle();
        Rectangle bounds = new Rectangle();
        SwingUtilities.invokeAndWait(() -> bounds.setBounds(window.getBounds()));
        ImageIO.write(robot.createScreenCapture(bounds), "png", new File(path));
    }

    private static void mouse(int type, int flags, int x, int y) {
        canvas.dispatchEvent(new MouseEvent(canvas, type, System.currentTimeMillis(), flags, x, y, 1, false));
    }

    private static void tab(int i) {
        for (Component c : window.getContentPane().getComponents())
            if (c instanceof JTabbedPane)
                ((JTabbedPane) c).setSelectedIndex(i);
    }

    private static void reload() throws Exception {
        Path dir = Files.createTempDirectory("plot-refresh-");
        Path file = dir.resolve("live.sdds");
        String table = "SDDS1\n&column name=x,type=double &end\n&column name=y,type=double &end\n"
                + "&column name=z,type=double &end\n&data mode=ascii &end\n1\n0 0 10\n1\n1 1 20\n";
        try {
            Files.writeString(file, table);
            PlotSeries series = PlotSeries.open(List.of(file));
            SwingUtilities.invokeAndWait(() -> {
                canvas.view.copy(new PlotRenderer.View());
                canvas.view.refresh = 1;
                canvas.view.loop = false;
                canvas.view.reverse = true;
                canvas.view.delay = 100;
                window.showSeries(series, series.first.automatic(2), 2);
            });
            await("live file", () -> canvas.frame.data.values[2][0] == 20);
            SwingUtilities.invokeAndWait(() -> click("Play"));
            await("reverse playback", () -> canvas.frame.data.values[2][0] == 10 && find(window, "Play") != null);
            Files.writeString(file, table.replace("0 0 10", "0 0 100"));
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 2000));
            await("live update", () -> canvas.frame.data.values[2][0] == 100);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    public static void main(String[] args) throws Exception {
        try {
            SwingUtilities.invokeAndWait(() -> {
                window = new PlotWindow(new PlotRenderer.View());
                canvas = window.canvas;
                PlotData.Source s = Plotter.example();
                window.showSource(s, s.defaults(false, 1), 1, "Example   /   Beam intensity", null);
            });
            await("initial plot", () -> canvas.frame.data.surface());
            if (args.length > 0)
                shot(args[0]);
            SwingUtilities.invokeAndWait(() -> {
                select("Plot", PlotRenderer.Mode.Heatmap);
                tab(2);
                ((JTextField) find(window, "Contours")).setText("9");
                ((JTextField) find(window, "Title")).setText("Beam intensity   /   Example");
            });
            await("heat map", () -> canvas.view.mode == PlotRenderer.Mode.Heatmap);
            if (args.length > 1)
                shot(args[1]);
            SwingUtilities.invokeAndWait(() -> click("Apply settings"));
            await("style", () -> canvas.view.contours == 9);
            SwingUtilities.invokeAndWait(() -> mouse(MouseEvent.MOUSE_CLICKED, 0,
                    canvas.getWidth() / 2 - 82, canvas.getHeight() / 2 - 10));
            await("probe", () -> canvas.view.probe >= 0);
            if (args.length > 2)
                shot(args[2]);
            SwingUtilities.invokeAndWait(() -> mouse(MouseEvent.MOUSE_CLICKED, 0, canvas.getWidth() / 2,
                    canvas.getHeight() / 2));
            await("distance", () -> canvas.view.other >= 0 && canvas.view.other != canvas.view.probe);
            SwingUtilities.invokeAndWait(() -> {
                int center = canvas.getWidth() / 2, y = canvas.getHeight() / 2;
                mouse(MouseEvent.MOUSE_PRESSED, InputEvent.CTRL_DOWN_MASK, center - 65, y - 85);
                mouse(MouseEvent.MOUSE_DRAGGED, InputEvent.CTRL_DOWN_MASK, center + 82, y + 78);
                mouse(MouseEvent.MOUSE_RELEASED, InputEvent.CTRL_DOWN_MASK, center + 82, y + 78);
            });
            await("region", () -> canvas.view.region != null && canvas.view.region[0] < canvas.view.region[1]);
            SwingUtilities.invokeAndWait(() -> {
                click("Clear selection");
                tab(0);
                select("Plot", PlotRenderer.Mode.Auto);
            });
            await("clear", () -> canvas.view.region == null && canvas.view.mode == PlotRenderer.Mode.Auto);
            SwingUtilities.invokeAndWait(() -> click("Top"));
            await("top view", () -> canvas.view.elevation == 90);
            SwingUtilities.invokeAndWait(() -> {
                canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, 0, 0, 100, 100, 1, false));
                canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_DRAGGED, 0, 0, 120, 80, 1, false));
                canvas.dispatchEvent(new MouseWheelEvent(canvas, MouseEvent.MOUSE_WHEEL, 0, 0, 10, 10, 0,
                        false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, -1));
            });
            await("rotation and zoom", () -> canvas.view.elevation < 90 && canvas.view.zoom > 1);
            SwingUtilities.invokeAndWait(() -> {
                click("Reset");
                PlotData.Source s = PlotTest.grid();
                window.showSource(s, s.defaults(true, 1), 1, "Grid", null);
            });
            await("grid", () -> canvas.frame.data.ny == 3 && canvas.view.zoom == 1);
            SwingUtilities.invokeAndWait(() -> click("Play"));
            await("next page", () -> canvas.frame.data.page == 2);
            SwingUtilities.invokeAndWait(() -> {
                click("Pause");
                select("Layout", "XYZ columns");
                select("X", "time");
                select("Z", "height");
                select("Color", "heat");
            });
            await("XYZ selection", () -> canvas.frame.data.labels[0].equals("time")
                    && canvas.frame.data.values[2][0] == 7 && canvas.frame.data.values[3][0] == 5);
            SwingUtilities.invokeAndWait(() -> select("Layout", "Grid parameters"));
            await("return to grid", () -> canvas.frame.data.ny == 3);
            SwingUtilities.invokeAndWait(() -> select("Layout", "Matrix columns"));
            await("matrix", () -> canvas.frame.data.nx == 6 && canvas.frame.data.ny == 3);
            SwingUtilities.invokeAndWait(() -> {
                select("Layout", "Page sweep");
                select("X", "time");
                select("Y", "thetaMinimum");
                select("Z", "height");
                select("Plot", PlotRenderer.Mode.Waterfall);
            });
            await("page sweep", () -> canvas.frame.data.ny == 2 && canvas.frame.data.values[1][1] == 4);
            reload();
            System.out.println("jsdds3dplot GUI passed");
        } finally {
            if (window != null)
                SwingUtilities.invokeAndWait(window::dispose);
        }
    }
}
