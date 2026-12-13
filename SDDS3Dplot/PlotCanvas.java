package SDDS.java.SDDS3Dplot;

import java.awt.*;
import java.awt.event.*;
import java.util.function.Consumer;
import javax.swing.*;

/** Coalesce drag and resize events. Only one depth buffer is being computed at a time. */
final class PlotCanvas extends JComponent {
    static final String HINT = "Click to inspect    \u00b7    Ctrl-drag a region    \u00b7    Drag to rotate    \u00b7    Shift-drag to pan    \u00b7    Scroll to zoom";
    Runnable inspected = () -> {};
    private Rectangle selection;
    private boolean moving;
    private final Timer still = new Timer(130, e -> {
        moving = false;
        refresh();
    });
    final PlotRenderer.View view;
    PlotRenderer.Frame frame;
    private final Consumer<String> status;
    private PlotData data;
    private String title, error;
    private boolean running, pending;

    PlotCanvas(PlotRenderer.View view, Consumer<String> status) {
        this.view = view;
        still.setRepeats(false);
        this.status = status;
        setOpaque(true);
        setBackground(new Color(0x101c2e));
        addComponentListener(new ComponentAdapter() {
            public void componentResized(ComponentEvent e) { refresh(); }
        });
        MouseAdapter mouse = new MouseAdapter() {
            Point last;

            public void mousePressed(MouseEvent e) {
                last = e.getPoint();
                if (e.isControlDown() && ready())
                    selection = new Rectangle(last);
            }

            public void mouseReleased(MouseEvent e) {
                if (selection == null)
                    return;
                Rectangle rect = selection;
                selection = null;
                repaint();
                if (frame == null || frame.data != data || rect.width < 3 || rect.height < 3)
                    return;
                double[] region = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                        Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
                for (int y = Math.max(0, rect.y); y <= Math.min(getHeight() - 1, rect.y + rect.height); y++)
                    for (int x = Math.max(0, rect.x); x <= Math.min(getWidth() - 1, rect.x + rect.width); x++) {
                        int row = frame.pick(x, y);
                        if (row >= 0) {
                            for (int a = 0; a < 2; a++) {
                                region[a * 2] = Math.min(region[a * 2], data.values[a][row]);
                                region[a * 2 + 1] = Math.max(region[a * 2 + 1], data.values[a][row]);
                            }
                        }
                    }
                if (Double.isFinite(region[0])) {
                    view.region = region;
                    view.probe = view.other = -1;
                    inspected.run();
                    refresh();
                } else {
                    status.accept("No samples inside the rectangle.");
                }
            }

            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    camera(37, 31);
                } else if (ready() && frame.data == data && !e.isControlDown()) {
                    int row = frame.pick(e.getX(), e.getY());
                    if (row < 0)
                        return;
                    if (!Analysis.inside(data, view.region, row))
                        view.region = null;
                    view.other = view.probe;
                    view.probe = row;
                    inspected.run();
                    refresh();
                }
            }

            public void mouseDragged(MouseEvent e) {
                if (last == null)
                    return;
                if (selection != null) {
                    selection = new Rectangle(last);
                    selection.add(e.getPoint());
                    repaint();
                    return;
                }
                moving = true;
                still.restart();
                double x = e.getX() - last.x, y = e.getY() - last.y;
                last = e.getPoint();
                if (e.isShiftDown() || SwingUtilities.isRightMouseButton(e)) {
                    view.dx += x / getWidth();
                    view.dy += y / getHeight();
                } else {
                    view.azimuth = (view.azimuth + x * .5) % 360;
                    view.elevation = Math.min(90, Math.max(-90, view.elevation + y * .4));
                }
                refresh();
            }

            public void mouseWheelMoved(MouseWheelEvent e) {
                moving = true;
                still.restart();
                view.zoom = Math.max(.15, Math.min(8, view.zoom * Math.pow(1.12, -e.getPreciseWheelRotation())));
                refresh();
            }

            public void mouseExited(MouseEvent e) { status.accept(HINT); }

            public void mouseMoved(MouseEvent e) {
                int i = frame == null ? -1 : frame.pick(e.getX(), e.getY());
                if (i < 0) {
                    status.accept(HINT);
                    return;
                }
                PlotData d = frame.data;
                StringBuilder text = new StringBuilder(d.estimated ? "Interpolated sample " : "Sample ").append(i + 1);
                for (int a = 0; a < (d.values[2] == d.values[3] ? 3 : 4); a++)
                    text.append("      ").append(d.labels[a]).append(" = ").append(d.values[a][i]);
                status.accept(text.toString());
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    void camera(double azimuth, double elevation) {
        view.azimuth = azimuth;
        view.elevation = elevation;
        view.zoom = 1;
        view.dx = view.dy = 0;
        refresh();
    }

    void setData(PlotData next, String title) {
        data = next;
        this.title = title;
        error = null;
        refresh();
    }

    void failed(String message) {
        data = null;
        pending = false;
        frame = null;
        error = message;
        repaint();
    }

    boolean busy() {
        return running || pending;
    }

    boolean ready() {
        return frame != null && !busy();
    }

    void refresh() {
        int w = getWidth(), h = getHeight();
        if (data == null || w <= 0 || h <= 0)
            return;
        if (running) {
            pending = true;
            return;
        }
        running = true;
        pending = false;
        PlotData sample = data;
        String name = title;
        PlotRenderer.View snapshot = new PlotRenderer.View(view);
        snapshot.preview = moving && sample.size > 30000;
        new SwingWorker<PlotRenderer.Frame, Void>() {
            protected PlotRenderer.Frame doInBackground() {
                return PlotRenderer.render(sample, snapshot, name, w, h);
            }

            protected void done() {
                running = false;
                if (sample == data) {
                    try {
                        frame = get();
                        error = null;
                    } catch (Exception e) {
                        frame = null;
                        error = Plotter.message(e);
                    }
                    repaint();
                }
                if (pending)
                    refresh();
            }
        }.execute();
    }

    protected void paintComponent(Graphics g) {
        if (frame != null) {
            g.drawImage(frame.image, 0, 0, getWidth(), getHeight(), null);
            if (selection != null) {
                g.setColor(new Color(92, 179, 255, 70));
                g.fillRect(selection.x, selection.y, selection.width, selection.height);
                g.setColor(Color.WHITE);
                g.drawRect(selection.x, selection.y, selection.width, selection.height);
            }
        } else {
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            String text = error == null ? "Preparing plot\u2026" : error;
            int x = 32, y = getHeight() / 2;
            for (String word : text.split("\\s+")) {
                int length = g.getFontMetrics().stringWidth(word + " ");
                if (x + length > getWidth() - 24) {
                    x = 32;
                    y += 22;
                }
                g.drawString(word, x, y);
                x += length;
            }
        }
    }
}
