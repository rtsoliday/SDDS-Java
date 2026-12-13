package SDDS.java.SDDS3Dplot;

import java.awt.*;
import java.util.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** The form and the command line share validation and option names. */
final class StylePanel extends JPanel {
    private final Map<String, JTextField> fields = new LinkedHashMap<>();
    private final JCheckBox[] logs = new JCheckBox[4];
    private final JCheckBox lighting = new JCheckBox("Shade surface facets");
    private final PlotRenderer.View view;

    StylePanel(PlotRenderer.View view, Runnable apply) {
        this.view = view;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(new Color(0xf1f5f8));
        setBorder(new EmptyBorder(10, 14, 14, 14));
        heading("SCALES");
        JPanel scales = new JPanel(new GridLayout(1, 4));
        scales.setOpaque(false);
        for (int a = 0; a < 4; a++) {
            logs[a] = new JCheckBox(new String[]{"X","Y","Z","Color"}[a]);
            logs[a].setOpaque(false);
            scales.add(logs[a]);
        }
        addRow(new JLabel("Logarithmic axes"), 22);
        addRow(scales, 28);
        heading("SURFACE");
        lighting.setOpaque(false);
        addRow(lighting, 28);
        field("Contours", "contours", "0 disables the overlay, up to 256 levels");
        field("Opacity", "opacity", "0 to 1");
        field("Colors", "colors", "Custom stops, for example 182044,0fa88b,f9de77");
        field("IDW grid", "interpolate", "Blank for original data, or 2 to 512 samples per axis");
        heading("TITLES AND EXPORT");
        field("Title", "title", "Leave blank to show the file name");
        field("X label", "xlabel", "Override X label");
        field("Y label", "ylabel", "Override Y label");
        field("Z label", "zlabel", "Override height label");
        field("Color label", "colorlabel", "Override legend title");
        field("Note", "annotation", "Text below the plot");
        field("Parameters", "parameters", "Comma-separated SDDS parameter names or *");
        field("Font", "font", "Java font family");
        field("Font size", "fontsize", "8-72, or blank for automatic sizing");
        field("Image size", "size", "Export size in pixels, e.g. 2400x1800");
        field("Reload (s)", "refresh", "Check files for changes at this interval, 0 to turn off");
        JButton button = new JButton("Apply settings");
        button.addActionListener(e -> {
            try {
                commit();
                apply.run();
            } catch (IllegalArgumentException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Plot settings", JOptionPane.ERROR_MESSAGE);
            }
        });
        add(Box.createVerticalStrut(8));
        addRow(button, 34);
        reset();
    }

    private void heading(String name) {
        JLabel label = new JLabel(name);
        label.setForeground(new Color(0x006960));
        addRow(label, 28);
    }

    private void field(String label, String key, String hint) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(2, 0, 2, 0));
        JLabel text = new JLabel(label);
        text.setPreferredSize(new Dimension(92, 24));
        JTextField input = new JTextField(12);
        fields.put(key, input);
        input.setToolTipText(hint);
        text.setLabelFor(input);
        row.add(text, BorderLayout.WEST);
        row.add(input);
        addRow(row, 31);
    }

    private void addRow(JComponent row, int h) {
        row.setAlignmentX(0);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        row.setPreferredSize(new Dimension(240, h));
        add(row);
    }

    void reset() {
        for (int i = 0; i < 4; i++)
            logs[i].setSelected(view.log[i]);
        lighting.setSelected(view.lighting);
        for (JTextField field : fields.values())
            field.setText("");
        for (String entry : new PlotOptions(view).entries()) {
            int eq = entry.indexOf('=');
            JTextField field = fields.get(entry.substring(0, eq).toLowerCase(Locale.ROOT));
            if (field != null)
                field.setText(entry.substring(eq + 1));
        }
    }

    private void commit() {
        PlotRenderer.View copy = new PlotRenderer.View(view);
        copy.custom = null;
        copy.interpolate = copy.contours = copy.fontSize = copy.refresh = 0;
        copy.opacity = 1;
        copy.fontName = Font.SANS_SERIF;
        copy.title = copy.parameters = copy.annotation = "";
        Arrays.fill(copy.labels, "");
        copy.lighting = lighting.isSelected();
        for (int i = 0; i < 4; i++)
            copy.log[i] = logs[i].isSelected();
        PlotOptions o = new PlotOptions(copy);
        for (Map.Entry<String, JTextField> item : fields.entrySet()) {
            String value = item.getValue().getText().trim();
            if (!value.isEmpty())
                o.apply(item.getKey(), value);
        }
        if (view.interpolate != copy.interpolate)
            copy.probe = copy.other = -1;
        view.copy(copy);
    }
}
