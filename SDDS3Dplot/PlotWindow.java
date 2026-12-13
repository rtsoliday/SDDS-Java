package SDDS.java.SDDS3Dplot;

import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class PlotWindow extends JFrame {
    private static final Color INK = new Color(0x172b46), TEAL = new Color(0x006960);
    private static final Color PANEL = new Color(0xf1f5f8), LINE = new Color(0xcad6df);
    private static final String GRID = "Grid parameters", XYZ = "XYZ columns";
    private static final String ARRAY = "2D array", MATRIX = "Matrix columns", PAGES = "Page sweep";
    private final JTabbedPane tabs = new JTabbedPane();
    private final JSlider scrub = new JSlider(1, 1, 1);
    private final JCheckBox reverse = new JCheckBox("Reverse"), loop = new JCheckBox("Loop");
    private final JCheckBox fixed = new JCheckBox("Fixed scales"), axes = new JCheckBox("Axes"), mesh = new JCheckBox("Mesh");
    private final JSpinner delay = new JSpinner(new SpinnerNumberModel(500, 40, 60000, 50));
    private final Timer watcher = new Timer(1000, e -> reloadIfChanged());
    private final Inspector inspector;
    private final StylePanel style;
    private PlotSeries series;
    private long[] changes;
    private final JLabel status = new JLabel(PlotCanvas.HINT);
    private final JComboBox<String> layout = new JComboBox<>();
    private final JComboBox<String> x = new JComboBox<>(), y = new JComboBox<>();
    private final JComboBox<String> z = new JComboBox<>(), color = new JComboBox<>();
    private final JComboBox<PlotRenderer.Mode> mode = new JComboBox<>(PlotRenderer.Mode.values());
    private final JComboBox<PlotRenderer.Palette> palette = new JComboBox<>(PlotRenderer.Palette.values());
    private final JComboBox<PlotRenderer.Background> background = new JComboBox<>(PlotRenderer.Background.values());
    private final JSpinner page = new JSpinner(), point = new JSpinner(new SpinnerNumberModel(5, 1, 30, 1));
    private final JLabel total = new JLabel();
    private final JButton play = button("Play", this::playPause);
    private final Timer timer = new Timer(500, e -> advance());
    private final PlotRenderer.View view;
    final PlotCanvas canvas;
    private PlotData.Source source;
    private PlotData data;
    private Path path;
    private String name;
    private boolean updating, loading, mappingBusy, remap;

    PlotWindow(PlotRenderer.View view) {
        super("SDDS 3D Plotter");
        this.view = view;
        canvas = new PlotCanvas(view, status::setText);
        inspector = new Inspector(() -> {
            clearProbe();
            inspect();
            canvas.refresh();
        }, this::saveData);
        style = new StylePanel(view, () -> {
            configureRefresh();
            select();
            tabs.setSelectedIndex(0);
        });
        canvas.inspected = () -> {
            stop();
            if (tabs.getSelectedIndex() == 1)
                inspect();
            else
                tabs.setSelectedIndex(1);
        };
        UIManager.put("ComboBox.disabledForeground", new Color(0x536882));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            public void windowClosed(WindowEvent e) { timer.stop(); watcher.stop(); }
        });
        add(toolbar(), BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);
        tabs.addTab("Plot", scroll(controls()));
        tabs.addTab("Inspect", inspector);
        tabs.addTab("Style", scroll(style));
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1)
                inspect();
        });
        tabs.setPreferredSize(new Dimension(320, 600));
        add(tabs, BorderLayout.EAST);
        status.setBorder(new EmptyBorder(9, 20, 9, 12));
        status.setOpaque(true);
        status.setBackground(Color.WHITE);
        status.setForeground(INK);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(playback(), BorderLayout.NORTH);
        bottom.add(status, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(e -> open(), KeyStroke.getKeyStroke("control O"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> export(), KeyStroke.getKeyStroke("control S"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setTransferHandler(new TransferHandler() {
            public boolean canImport(TransferSupport s) {
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }
            public boolean importData(TransferSupport s) {
                if (!canImport(s))
                    return false;
                try {
                    java.util.List<?> files = (java.util.List<?>) s.getTransferable()
                            .getTransferData(DataFlavor.javaFileListFlavor);
                    load(files.stream().map(f -> ((File) f).toPath()).collect(Collectors.toList()), false);
                    return true;
                } catch (Exception e) {
                    problem(Plotter.message(e));
                    return false;
                }
            }
        });
        setMinimumSize(new Dimension(850, 600));
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1240, screen.width - 24), Math.min(850, screen.height - 36));
        setLocationRelativeTo(null);
    }

    private static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setBackground(Color.WHITE);
        b.setForeground(INK);
        b.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
                new EmptyBorder(7, 13, 7, 13)));
        if (action != null)
            b.addActionListener(e -> action.run());
        return b;
    }

    private static JScrollPane scroll(JPanel content) {
        JScrollPane scroll = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    private JPanel playback() {
        JPanel p = new JPanel(new BorderLayout(14, 0));
        p.setBorder(new EmptyBorder(5, 18, 4, 12));
        p.setBackground(PANEL);
        scrub.setOpaque(false);
        scrub.addChangeListener(e -> {
            if (!updating && !scrub.getValueIsAdjusting()) {
                stop();
                page.setValue(scrub.getValue());
            }
        });
        p.add(new JLabel("Page"), BorderLayout.WEST);
        p.add(scrub);
        JPanel switches = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        switches.setOpaque(false);
        switches.add(new JLabel("Delay (ms)"));
        switches.add(delay);
        for (JCheckBox b : List.of(reverse, loop, fixed)) {
            b.setOpaque(false);
            switches.add(b);
        }
        p.add(switches, BorderLayout.EAST);
        delay.addChangeListener(e -> {
            view.delay = (int) delay.getValue();
            timer.setDelay(view.delay);
            timer.setInitialDelay(view.delay);
        });
        reverse.addActionListener(e -> view.reverse = reverse.isSelected());
        loop.addActionListener(e -> view.loop = loop.isSelected());
        fixed.addActionListener(e -> {
            view.fixed = fixed.isSelected();
            select();
        });
        return p;
    }

    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBorder(new EmptyBorder(10, 16, 10, 16));
        bar.setBackground(Color.WHITE);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        JLabel title = new JLabel("SDDS   /   3D Plotter    ");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
        title.setForeground(INK);
        left.add(title);
        left.add(button("Open\u2026", this::open));
        JButton save = button("Export image\u2026", this::export);
        save.setBackground(TEAL);
        save.setForeground(Color.WHITE);
        left.add(save);
        JButton tools = button("Tools", null);
        JPopupMenu menu = new JPopupMenu();
        menu.add("Open files together...").addActionListener(e -> open());
        menu.add("Reload now").addActionListener(e -> load(series.paths, true));
        menu.addSeparator();
        menu.add("Save preset...").addActionListener(e -> savePreset());
        menu.add("Load preset...").addActionListener(e -> loadPreset());
        menu.add("Show command...").addActionListener(e -> command());
        menu.addSeparator();
        menu.add("Export animated GIF...").addActionListener(e -> saveImage(true));
        menu.add("Export at view size...").addActionListener(e -> exportCurrent());
        tools.addActionListener(e -> menu.show(tools, 0, tools.getHeight()));
        left.add(tools);
        bar.add(left);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(new JLabel("Page"));
        page.setPreferredSize(new Dimension(76, 31));
        page.addChangeListener(e -> {
            if (updating)
                return;
            updating = true;
            scrub.setValue(currentPage());
            updating = false;
            select();
        });
        right.add(page);
        right.add(total);
        right.add(play);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private static void section(JPanel box, String text) {
        JLabel heading = new JLabel(text);
        heading.setForeground(TEAL);
        heading.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        heading.setAlignmentX(0);
        heading.setBorder(new EmptyBorder(18, 0, 9, 0));
        box.add(heading);
    }

    private static void row(JPanel box, String name, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setOpaque(false);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 39));
        p.setAlignmentX(0);
        p.setBorder(new EmptyBorder(3, 0, 3, 0));
        if (!name.isEmpty()) {
            JLabel label = new JLabel(name);
            label.setLabelFor(c);
            label.setPreferredSize(new Dimension(81, 32));
            label.setForeground(INK);
            p.add(label, BorderLayout.WEST);
        }
        c.setBackground(Color.WHITE);
        c.setForeground(INK);
        c.setPreferredSize(new Dimension(146, 32));
        p.add(c);
        box.add(p);
    }

    private JPanel controls() {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBackground(PANEL);
        box.setBorder(new EmptyBorder(2, 18, 20, 18));
        section(box, "DATA");
        row(box, "Layout", layout);
        row(box, "X", x);
        row(box, "Y", y);
        row(box, "Z", z);
        row(box, "Color", color);
        layout.addActionListener(e -> {
            if (!updating) {
                try {
                    clearProbe();
                    Arrays.fill(view.limits, null);
                    PlotData.Mapping m = initial((String) layout.getSelectedItem());
                    setMapping(m, m.kind.equals("pages") ? 1 : currentPage());
                } catch (IllegalArgumentException ex) {
                    canvas.failed(ex.getMessage());
                }
            }
        });
        for (JComboBox<String> field : Arrays.asList(x, y, z, color))
            field.addActionListener(e -> {
                if (!updating) {
                    Arrays.fill(view.limits, null);
                    clearProbe();
                    select();
                }
            });
        section(box, "APPEARANCE");
        mode.setSelectedItem(view.mode);
        palette.setSelectedItem(view.palette);
        background.setSelectedItem(view.background);
        row(box, "Plot", mode);
        row(box, "Palette", palette);
        row(box, "Backdrop", background);
        row(box, "Point size", point);
        mode.addActionListener(e -> {
            if (updating) return;
            view.mode = (PlotRenderer.Mode) mode.getSelectedItem();
            canvas.refresh();
        });
        palette.addActionListener(e -> {
            if (updating) return;
            view.custom = null;
            style.reset();
            view.palette = (PlotRenderer.Palette) palette.getSelectedItem();
            canvas.refresh();
        });
        background.addActionListener(e -> {
            if (updating) return;
            view.background = (PlotRenderer.Background) background.getSelectedItem();
            canvas.refresh();
        });
        point.addChangeListener(e -> {
            if (updating) return;
            view.pointSize = (int) point.getValue();
            canvas.refresh();
        });
        JPanel checks = new JPanel(new GridLayout(1, 2));
        checks.setOpaque(false);

        axes.setOpaque(false);
        mesh.setOpaque(false);
        axes.addActionListener(e -> {
            view.axes = axes.isSelected();
            canvas.refresh();
        });
        mesh.addActionListener(e -> {
            view.mesh = mesh.isSelected();
            canvas.refresh();
        });
        checks.add(axes);
        checks.add(mesh);
        row(box, "", checks);
        row(box, "", button("Axis and color ranges\u2026", this::ranges));
        section(box, "VIEW");
        JPanel views = new JPanel(new GridLayout(1, 3, 5, 0));
        views.setOpaque(false);
        views.add(button("Reset", () -> canvas.camera(37, 31)));
        views.add(button("Top", () -> canvas.camera(0, 90)));
        views.add(button("Front", () -> canvas.camera(0, 0)));
        row(box, "", views);
        JButton inspect = button("Inspect samples and profiles", () -> tabs.setSelectedIndex(1));
        row(box, "", inspect);
        box.add(Box.createVerticalGlue());
        return box;
    }

    void showSource(PlotData.Source s, PlotData.Mapping m, int first, String name, Path path) {
        showSeries(new PlotSeries(s, name, path == null ? List.of() : List.of(path)), m, first);
    }

    void showSeries(PlotSeries next, PlotData.Mapping m, int first) {
        stop();
        series = next;
        source = series.first;
        name = series.name;
        path = series.paths.isEmpty() ? null : series.paths.get(0);
        setTitle(name + "  \u2014  SDDS 3D Plotter");
        updating = true;
        layout.removeAllItems();
        if ((source.named || source.indexed) && !source.columns.isEmpty()) layout.addItem(GRID);
        if (source.columns.size() >= 3) layout.addItem(XYZ);
        if (!source.arrays.isEmpty()) layout.addItem(ARRAY);
        if (!source.columns.isEmpty()) layout.addItem(MATRIX);
        if (source.file.pageCount() > 1 && source.columns.size() >= 2) layout.addItem(PAGES);
        layout.setEnabled(layout.getItemCount() > 1);
        mode.setSelectedItem(view.mode);
        palette.setSelectedItem(view.palette);
        background.setSelectedItem(view.background);
        point.setValue(view.pointSize);
        delay.setValue(view.delay);
        axes.setSelected(view.axes);
        mesh.setSelected(view.mesh);
        fixed.setSelected(view.fixed);
        reverse.setSelected(view.reverse);
        loop.setSelected(view.loop);
        style.reset();
        setMapping(m, first);
        configureRefresh();
        if (!isVisible())
            setVisible(true);
    }

    private PlotData.Mapping initial(String type) {
        if (ARRAY.equals(type))
            return new PlotData.Mapping("array", null, null, source.arrays.get(0), null);
        if (MATRIX.equals(type))
            return new PlotData.Mapping("matrix", "-", null, "*", null);
        if (PAGES.equals(type))
            return new PlotData.Mapping("pages", source.columns.get(0), "-", source.columns.get(1), null);
        return source.defaults(GRID.equals(type), currentPage());
    }

    private void setMapping(PlotData.Mapping m, int first) {
        updating = true;
        int pages = series.pages(m);
        page.setModel(new SpinnerNumberModel(first, 1, pages, 1));
        total.setText("of " + pages);
        scrub.setMaximum(pages);
        scrub.setValue(first);
        for (JComponent control : List.of(page, play, scrub, delay, reverse, loop, fixed))
            control.setEnabled(pages > 1);
        boolean array = m.kind.equals("array"), matrix = m.kind.equals("matrix"), sweep = m.kind.equals("pages");
        boolean ordinary = !array && !matrix && !sweep;
        layout.setSelectedItem(array ? ARRAY : matrix ? MATRIX : sweep ? PAGES : m.grid() ? GRID : XYZ);
        for (JComboBox<String> field : List.of(x, y, z, color)) {
            field.setEditable(false);
            field.setModel(new DefaultComboBoxModel<>(source.columns.toArray(new String[0])));
        }
        if (array) {
            for (JComboBox<String> axis : List.of(x, y)) {
                axis.removeAllItems();
                axis.addItem("-");
                for (String n : source.file.getArrayNames())
                    if (source.file.getArrayDimensions(source.file.getArrayIndex(n)) == 1)
                        axis.addItem(n);
            }
            z.setModel(new DefaultComboBoxModel<>(source.arrays.toArray(new String[0])));
        }
        if (matrix) {
            x.insertItemAt("-", 0);
            z.insertItemAt("*", 0);
            z.setEditable(true);
        }
        z.setToolTipText(matrix ? "Type a pattern such as HLine* or a comma-separated list." : "Height field");
        if (sweep) {
            y.setModel(new DefaultComboBoxModel<>(source.parameters.toArray(new String[0])));
            y.insertItemAt("-", 0);
        }
        x.setEnabled(!m.grid());
        y.setEnabled(!m.grid() && !matrix);
        color.setEnabled(ordinary);
        color.insertItemAt("Same as Z", 0);
        x.setSelectedItem(array && m.x == null ? "-" : m.x);
        y.setSelectedItem(array && m.y == null ? "-" : m.y);
        z.setSelectedItem(m.z);
        if (m.color.equals(m.z))
            color.setSelectedIndex(0);
        else
            color.setSelectedItem(m.color);
        updating = false;
        select();
    }

    private PlotData.Mapping mapping() {
        String type = (String) layout.getSelectedItem();
        String a = (String) x.getSelectedItem(), b = (String) y.getSelectedItem(), h = (String) z.getSelectedItem();
        if (ARRAY.equals(type)) return new PlotData.Mapping("array", a, b, h, null);
        if (MATRIX.equals(type)) return new PlotData.Mapping("matrix", a, null, h, null);
        if (PAGES.equals(type)) return new PlotData.Mapping("pages", a, b, h, null);
        return new PlotData.Mapping(GRID.equals(type) ? null : a, GRID.equals(type) ? null : b, h,
                color.getSelectedIndex() == 0 ? null : (String) color.getSelectedItem());
    }

    private void clearProbe() {
        view.probe = view.other = -1;
        view.region = null;
    }

    private void inspect() {
        inspector.update(mappingBusy ? null : data, view);
    }

    private int currentPage() {
        return (int) page.getValue();
    }

    private void select() {
        if (updating)
            return;
        if (mappingBusy) {
            remap = true;
            return;
        }
        mappingBusy = true;
        remap = false;
        int index = currentPage();
        PlotSeries snapshot = series;
        PlotRenderer.View settings = new PlotRenderer.View(view);
        PlotData.Mapping mapping = mapping();
        if (tabs.getSelectedIndex() == 1)
            inspector.update(null, view);
        new SwingWorker<PlotData, Void>() {
            protected PlotData doInBackground() {
                return snapshot.data(mapping, index, settings);
            }
            protected void done() {
                mappingBusy = false;
                if (remap) {
                    select();
                    return;
                }
                try {
                    data = get();
                    if (mapping.grid()) {
                        updating = true;
                        x.setModel(new DefaultComboBoxModel<>(new String[] {data.labels[0]}));
                        y.setModel(new DefaultComboBoxModel<>(new String[] {data.labels[1]}));
                        updating = false;
                    }
                    canvas.setData(data, name);
                    if (tabs.getSelectedIndex() == 1)
                        inspect();
                } catch (Exception e) {
                    stop();
                    data = null;
                    canvas.failed(Plotter.message(e));
                }
            }
        }.execute();
    }

    private void stop() {
        timer.stop();
        play.setText("Play");
    }

    private void playPause() {
        if (timer.isRunning()) {
            stop();
        } else {
            play.setText("Pause");
            timer.start();
        }
    }

    private void advance() {
        if (mappingBusy || canvas.busy() || loading)
            return;
        int n = scrub.getMaximum();
        int next = currentPage() + (view.reverse ? -1 : 1);
        if (next < 1 || next > n) {
            if (!view.loop) {
                stop();
                return;
            }
            next = next < 1 ? n : 1;
        }
        page.setValue(next);
    }

    private void ranges() {
        stop();
        if (data == null || mappingBusy)
            return;
        JPanel box = new JPanel(new GridLayout(0, 3, 8, 6));
        box.add(new JLabel("Blank for auto"));
        box.add(new JLabel("Minimum"));
        box.add(new JLabel("Maximum"));
        JTextField[] fields = new JTextField[8];
        for (int a = 0; a < 4; a++) {
            box.add(new JLabel((a == 3 ? "Color   " : "XYZ".charAt(a) + "   ") + data.labels[a]));
            for (int k = 0; k < 2; k++) {
                JTextField field = fields[2 * a + k] = new JTextField(12);
                PlotData.Range r = view.limits[a];
                if (r != null)
                    field.setText(Double.toString(k == 0 ? r.low : r.high));
                field.setToolTipText("Auto " + (k == 0 ? data.ranges[a].low : data.ranges[a].high));
                box.add(field);
            }
        }
        while (true) {
            int choice = JOptionPane.showOptionDialog(this, box, "Axis and color ranges",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                    new String[] {"Apply", "Auto all", "Cancel"}, "Apply");
            if (choice < 0 || choice == 2)
                return;
            PlotData.Range[] next = new PlotData.Range[4];
            try {
                if (choice == 0)
                    for (int a = 0; a < 4; a++) {
                        String lo = fields[2 * a].getText().trim(), hi = fields[2 * a + 1].getText().trim();
                        if (lo.isEmpty() && hi.isEmpty())
                            continue;
                        double min = Double.parseDouble(lo), max = Double.parseDouble(hi);
                        if (!(min < max))
                            throw new IllegalArgumentException();
                        next[a] = new PlotData.Range(min, max);
                    }
                view.limits = next;
                canvas.refresh();
                return;
            } catch (IllegalArgumentException e) {
                problem("Set both limits with the minimum below the maximum, or leave both blank.");
            }
        }
    }

    private JFileChooser chooser() {
        return path == null ? new JFileChooser() : new JFileChooser(path.toAbsolutePath().getParent().toFile());
    }

    private void open() {
        stop();
        JFileChooser chooser = chooser();
        chooser.setMultiSelectionEnabled(true);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            load(Arrays.stream(chooser.getSelectedFiles()).map(File::toPath).collect(Collectors.toList()), false);
    }

    private long[] modified() {
        return series.paths.stream().mapToLong(p -> p.toFile().lastModified()).toArray();
    }

    private void configureRefresh() {
        watcher.stop();
        if (view.refresh > 0 && !series.paths.isEmpty()) {
            changes = modified();
            watcher.setInitialDelay(view.refresh * 1000);
            watcher.setDelay(view.refresh * 1000);
            watcher.start();
        }
    }

    private void reloadIfChanged() {
        if (!loading && !mappingBusy && isShowing() && isEnabled() && !Arrays.equals(changes, modified()))
            load(series.paths, true);
    }

    private void load(List<Path> files, boolean reload) {
        if (loading || files.isEmpty())
            return;
        boolean resume = timer.isRunning() && reload;
        stop();
        loading = true;
        status.setText("Opening " + files.get(0));
        PlotData.Mapping old = reload ? mapping() : null;
        PlotRenderer.View options = new PlotRenderer.View(view);
        int requested = currentPage();
        new SwingWorker<PlotSeries, Void>() {
            PlotData.Mapping m;
            int first;
            protected PlotSeries doInBackground() throws Exception {
                PlotSeries next = PlotSeries.open(files);
                m = reload ? old : next.first.automatic(1);
                first = reload ? Math.min(requested, next.pages(m)) : 1;
                if (reload)
                    next.data(m, first, options);
                return next;
            }
            protected void done() {
                loading = false;
                if (!isDisplayable())
                    return;
                status.setText(PlotCanvas.HINT);
                try {
                    PlotSeries next = get();
                    if (!reload) {
                        view.copy(new PlotRenderer.View());
                        tabs.setSelectedIndex(0);
                    }
                    showSeries(next, m, first);
                    if (resume)
                        playPause();
                } catch (Exception e) {
                    if (reload) {
                        status.setText("Kept previous plot. Reload failed. " + Plotter.message(e));
                        if (resume)
                            playPause();
                    } else {
                        problem(Plotter.message(e));
                    }
                }
            }
        }.execute();
    }

    private Path destination(String suffix) {
        stop();
        JFileChooser chooser = chooser();
        chooser.setSelectedFile(new File((path == null ? "plot" : name) + suffix));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION)
            return null;
        Path target = chooser.getSelectedFile().toPath();
        try {
            series.protect(target);
        } catch (Exception e) {
            problem(Plotter.message(e));
            return null;
        }
        if (Files.exists(target) && JOptionPane.showConfirmDialog(this, "Replace " + target + "?",
                "Save", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
            return null;
        return target;
    }

    private interface WriteTask {
        void run() throws Exception;
    }

    private void write(Path path, WriteTask task) {
        if (path == null)
            return;
        status.setText("Writing " + path);
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                task.run();
                return null;
            }
            protected void done() {
                try {
                    get();
                    status.setText("Saved " + path);
                } catch (Exception e) {
                    status.setText(PlotCanvas.HINT);
                    problem(Plotter.message(e));
                }
            }
        }.execute();
    }

    private void saveData(Analysis a, String part) {
        Path p = destination("-" + part + ".sdds");
        write(p, () -> a.write(p, part));
    }

    private void export() {
        saveImage(false);
    }

    private void saveImage(boolean movie) {
        if (mappingBusy || loading || data == null) {
            problem("Wait for a valid plot before exporting.");
            return;
        }
        Path p = destination(movie ? ".gif" : ".png");
        if (p == null)
            return;
        PlotSeries snapshot = series;
        PlotData d = data;
        PlotData.Mapping map = mapping();
        PlotRenderer.View options = new PlotRenderer.View(view);
        write(p, () -> {
            if (p.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".gif"))
                Animation.write(p, snapshot, map, options);
            else if (movie)
                throw new java.io.IOException("Use a .gif file name for animation.");
            else
                Plotter.save(PlotRenderer.render(d, options, snapshot.name, options.width, options.height).image, p, null);
        });
    }

    private void exportCurrent() {
        if (!canvas.ready() || mappingBusy || canvas.frame.preview) {
            problem("Wait for a valid full-resolution plot.");
            return;
        }
        PlotRenderer.Frame frame = canvas.frame;
        Path p = destination(".png");
        write(p, () -> Plotter.save(frame.image, p, null));
    }

    private PlotOptions options() {
        PlotOptions o = new PlotOptions(view);
        o.mapping = mapping();
        o.page = currentPage();
        return o;
    }

    private void savePreset() {
        Path p = destination(".plot");
        List<String> settings = options().entries();
        write(p, () -> Files.write(p, settings));
    }

    private void loadPreset() {
        stop();
        JFileChooser chooser = chooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION)
            return;
        try {
            PlotOptions o = new PlotOptions(new PlotRenderer.View());
            o.load(chooser.getSelectedFile().toPath());
            PlotData.Mapping m = o.mapping == null ? mapping() : o.mapping;
            series.data(m, o.page, o.v);
            o.v.accelerated = view.accelerated; // Presentation pipeline is chosen at startup.
            view.copy(o.v);
            showSeries(series, m, o.page);
        } catch (Exception e) {
            problem(Plotter.message(e));
        }
    }

    private void command() {
        stop();
        JTextArea text = new JTextArea(options().command(series), 7, 60);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(false);
        text.selectAll();
        JOptionPane.showMessageDialog(this, new JScrollPane(text), "Reproduce plot", JOptionPane.PLAIN_MESSAGE);
    }

    private void problem(String message) {
        JOptionPane.showMessageDialog(this, message, "SDDS 3D Plotter", JOptionPane.ERROR_MESSAGE);
    }
}
