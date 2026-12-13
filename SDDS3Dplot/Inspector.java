package SDDS.java.SDDS3Dplot;

import java.awt.*;
import java.util.function.BiConsumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Profiles use physical coordinate spacing, including nonuniform axes. */
final class Inspector extends JPanel {
    private final JTextArea report = new JTextArea();
    private final Profile horizontal = new Profile(0), vertical = new Profile(1);
    private final JButton export = new JButton("Save SDDS...");
    private final JComboBox<String> part = new JComboBox<>(new String[]{"Region", "X profile", "Y profile"});
    private Analysis current;
    private int generation;

    Inspector(Runnable clear, BiConsumer<Analysis, String> save) {
        super(new BorderLayout(6, 6));
        setBorder(new EmptyBorder(10, 10, 10, 10));
        setBackground(new Color(0xf1f5f8));
        JPanel charts = new JPanel(new GridLayout(2, 1, 0, 5));
        charts.add(horizontal);
        charts.add(vertical);
        charts.setPreferredSize(new Dimension(250, 256));
        add(charts, BorderLayout.NORTH);
        report.setEditable(false);
        report.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        report.setBorder(new EmptyBorder(8, 9, 8, 9));
        report.setForeground(new Color(0x172b46));
        report.setLineWrap(true);
        report.setWrapStyleWord(true);
        add(new JScrollPane(report), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(2, 1, 0, 6));
        buttons.setOpaque(false);
        JPanel bottom = new JPanel(new GridLayout(1, 2, 5, 0));
        bottom.setOpaque(false);
        bottom.add(part);
        bottom.add(export);
        buttons.add(bottom);
        JButton reset = new JButton("Clear selection");
        buttons.add(reset);
        add(buttons, BorderLayout.SOUTH);
        reset.addActionListener(e -> clear.run());
        export.addActionListener(e -> {
            if (current != null)
                save.accept(current, new String[]{"region","x","y"}[part.getSelectedIndex()]);
        });
    }

    void update(PlotData d, PlotRenderer.View view) {
        int request = ++generation;
        current = null;
        export.setEnabled(false);
        report.setText(d == null ? "Waiting for a valid page." : "Measuring...");
        repaint();
        if (d == null)
            return;
        int row = view.probe, other = view.other;
        double[] region = view.region;
        new SwingWorker<Analysis, Void>() {
            protected Analysis doInBackground() {
                return new Analysis(d, region, row, other);
            }
            protected void done() {
                if (request != generation)
                    return;
                try {
                    current = get();
                    report.setText(d.fileName + "\n" + current.report());
                    export.setEnabled(true);
                } catch (Exception e) {
                    report.setText(Plotter.message(e));
                }
                report.setCaretPosition(0);
                repaint();
            }
        }.execute();
    }

    private final class Profile extends JPanel {
        private final int axis;
        Profile(int axis) {
            this.axis = axis;
            setBackground(Color.WHITE);
        }
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (current == null)
                return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            PlotData d = current.d;
            int[] rows = axis == 0 ? current.horizontal : current.vertical;
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(0x172b46));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            g.drawString((axis == 0 ? "X" : "Y") + " profile   /   " + d.labels[axis], 10, 17);
            g.setFont(g.getFont().deriveFont(Font.PLAIN, 11f));
            if (rows.length < 2) {
                g.drawString("Select a grid or interpolate for a profile.", 8, h / 2);
                g.dispose();
                return;
            }
            PlotData.Range x = new PlotData.Range(d.values[axis][rows[0]], d.values[axis][rows[rows.length - 1]]);
            PlotData.Range y = new PlotData.Range(current.min, current.max);
            g.setColor(new Color(0xe0e8ef));
            for (int i = 0; i <= 3; i++)
                g.drawLine(12, 28 + i * (h - 50) / 3, w - 12, 28 + i * (h - 50) / 3);
            g.setColor(new Color(0x486079));
            g.drawString(PlotRenderer.tick(x, 0), 10, h - 6);
            String last = PlotRenderer.tick(x, 1);
            g.drawString(last, w - 10 - g.getFontMetrics().stringWidth(last), h - 6);
            g.setStroke(new BasicStroke(1.8f));
            g.setColor(new Color(axis == 0 ? 0x007e78 : 0x476cc4));
            int px = -1, py = -1;
            for (int i : rows) {
                int u = 12 + (int) ((w - 24) * x.fraction(d.values[axis][i]));
                int v = h - 22 - (int) ((h - 50) * y.fraction(d.values[2][i]));
                if (px >= 0)
                    g.drawLine(px, py, u, v);
                if (i == current.selected)
                    g.fillOval(u - 4, v - 4, 8, 8);
                px = u;
                py = v;
            }
            g.dispose();
        }
    }
}
