package org.openstreetmap.josm.plugins.openaddresses;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.event.AncestorEvent;
import javax.swing.event.AncestorListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import org.openstreetmap.josm.gui.ExtendedDialog;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.plugins.openaddresses.SourceWidgets.Chip;
import org.openstreetmap.josm.plugins.openaddresses.SourceWidgets.SearchField;
import org.openstreetmap.josm.plugins.openaddresses.SourceWidgets.SourceList;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.tools.GBC;

/**
 * Source picker with layer-type toggles and a name filter.
 */
final class SourceDialog {
    static final String PREF_LAYERS = "openaddresses.layers";
    static final String PREF_CONVERT = "openaddresses.convert-tags";

    record Selection(Source source, boolean clip, boolean convert) {
    }

    private final List<Source> sources;
    private final Map<Layer, Chip> toggles = new EnumMap<>(Layer.class);
    private final SearchField search = new SearchField(tr("Search sources, e.g. us/co/denver"));
    private final DefaultListModel<Source> model = new DefaultListModel<>();
    private final SourceList list = new SourceList(model);
    private final JLabel count = new JLabel();
    private final JCheckBox convert = new JCheckBox(tr("Convert attributes to OSM tags"));
    private final Box filters = Box.createHorizontalBox();

    private SourceDialog(List<Source> sources) {
        this.sources = sources;
    }

    /**
     * @param inView whether the sources were limited to the current map view
     * @return the chosen source, or null if cancelled
     */
    static Selection show(List<Source> sources, boolean inView) {
        return new SourceDialog(sources).open(inView);
    }

    private Selection open(boolean inView) {
        JCheckBox clip = controls(inView);

        PickerDialog dialog = new PickerDialog();
        dialog.setButtonIcons("download", "cancel");
        dialog.setContent(panel(inView, clip), false);
        dialog.setDefaultButton(1);
        dialog.setupDialog();

        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && list.getSelectedValue() != null) {
                    dialog.accept();
                }
            }
        });

        if (dialog.showDialog().getValue() != 1 || list.getSelectedValue() == null) {
            return null;
        }

        List<String> remember = new ArrayList<>();
        toggles.forEach((layer, toggle) -> {
            if (toggle.isSelected() || !toggle.isEnabled()) {
                remember.add(layer.id());
            }
        });
        Config.getPref().putList(PREF_LAYERS, remember);

        Config.getPref().putBoolean(PREF_CONVERT, convert.isSelected());

        return new Selection(list.getSelectedValue(), clip.isSelected(), convert.isSelected());
    }

    private JCheckBox controls(boolean inView) {
        List<String> enabled = Config.getPref().getList(PREF_LAYERS, null);

        for (Layer layer : Layer.values()) {
            long total = sources.stream().filter(s -> s.layer() == layer).count();
            Chip toggle = new Chip(tr(layer.label()), total, SourceWidgets.color(layer));
            toggle.setSelected(total > 0 && (enabled == null || enabled.contains(layer.id())));
            toggle.setEnabled(total > 0);
            toggle.addActionListener(e -> refresh());
            toggles.put(layer, toggle);
            if (filters.getComponentCount() > 0) {
                filters.add(Box.createHorizontalStrut(6));
            }
            filters.add(toggle);
        }

        bind("UP", -1);
        bind("DOWN", 1);
        search.field.addAncestorListener(new AncestorListener() {
            @Override
            public void ancestorAdded(AncestorEvent e) {
                search.field.requestFocusInWindow();
            }

            @Override
            public void ancestorRemoved(AncestorEvent e) {
            }

            @Override
            public void ancestorMoved(AncestorEvent e) {
            }
        });
        search.field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh();
            }
        });

        JCheckBox clip = new JCheckBox(tr("Only load data in the current view"), inView);
        clip.setEnabled(inView);
        convert.setSelected(Config.getPref().getBoolean(PREF_CONVERT, true));

        refresh();
        return clip;
    }

    private void bind(String key, int step) {
        String name = "openaddresses-select-" + key;
        search.field.getInputMap().put(KeyStroke.getKeyStroke(key), name);
        search.field.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (model.isEmpty()) {
                    return;
                }
                int index = Math.max(0, Math.min(model.size() - 1, list.getSelectedIndex() + step));
                list.setSelectedIndex(index);
                list.ensureIndexIsVisible(index);
            }
        });
    }

    private static final class PickerDialog extends ExtendedDialog {
        PickerDialog() {
            super(MainApplication.getMainFrame(), tr("Download OpenAddresses data"), tr("Download"), tr("Cancel"));
        }

        void accept() {
            buttonAction(0, null);
        }
    }

    private JPanel panel(boolean inView, JCheckBox clip) {
        JPanel panel = new JPanel(new GridBagLayout());
        Color muted = SourceWidgets.mix(panel.getForeground(), panel.getBackground(), 0.4);

        JLabel title = new JLabel(inView
            ? tr("Sources covering the current view")
            : tr("All OpenAddresses sources"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() + 3f));
        JLabel hint = new JLabel(tr("Pick a dataset to load as a reference layer"));
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN));
        hint.setForeground(muted);
        count.setFont(count.getFont().deriveFont(Font.PLAIN));
        count.setForeground(muted);

        JPanel bar = new JPanel(new BorderLayout());
        bar.add(filters, BorderLayout.WEST);
        bar.add(count, BorderLayout.EAST);

        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(600, 340));
        scroll.setBorder(BorderFactory.createLineBorder(
            SourceWidgets.mix(list.getForeground(), list.getBackground(), 0.8)));
        scroll.getVerticalScrollBar().setUnitIncrement(list.getFixedCellHeight() / 2);

        for (JCheckBox box : List.of(clip, convert)) {
            box.setFont(box.getFont().deriveFont(Font.PLAIN));
            box.setFocusPainted(false);
        }

        panel.add(title, GBC.eol());
        panel.add(hint, GBC.eol().insets(0, 2, 0, 12));
        panel.add(search, GBC.eol().fill(GBC.HORIZONTAL).insets(0, 0, 0, 10));
        panel.add(bar, GBC.eol().fill(GBC.HORIZONTAL).insets(0, 0, 0, 8));
        panel.add(scroll, GBC.eol().fill());
        panel.add(clip, GBC.eol().insets(0, 10, 0, 0));
        panel.add(convert, GBC.eol());
        return panel;
    }

    private void refresh() {
        Source selected = list.getSelectedValue();
        String text = search.field.getText().trim().toLowerCase(Locale.ROOT);

        List<Source> matches = new ArrayList<>();
        for (Source source : sources) {
            if (toggles.get(source.layer()).isSelected()
                    && (text.isEmpty() || source.source().toLowerCase(Locale.ROOT).contains(text))) {
                matches.add(source);
            }
        }

        model.clear();
        model.addAll(matches);

        if (selected != null && matches.contains(selected)) {
            list.setSelectedValue(selected, true);
        } else if (!model.isEmpty()) {
            list.setSelectedIndex(0);
        }
        count.setText(tr("{0} of {1}", model.size(), sources.size()));
    }
}
