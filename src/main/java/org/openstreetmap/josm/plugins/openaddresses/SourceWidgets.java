package org.openstreetmap.josm.plugins.openaddresses;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.ListCellRenderer;
import javax.swing.ListModel;
import javax.swing.ListSelectionModel;

import org.openstreetmap.josm.gui.widgets.JosmTextField;

/**
 * Custom painted controls for the source picker.
 */
final class SourceWidgets {
    static final Color ACCENT = new Color(0x2F6FDE);

    private SourceWidgets() {
    }

    static Color color(Layer layer) {
        return switch (layer) {
            case ADDRESSES -> new Color(0x2F6FDE);
            case PARCELS -> new Color(0xD9822B);
            case ROADS -> new Color(0x8E5BD0);
            case BUILDINGS -> new Color(0x2E9E6B);
        };
    }

    /**
     * @param t share of {@code b} in the result, 0 to 1
     */
    static Color mix(Color a, Color b, double t) {
        return new Color(
            (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
            (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
            (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        Object hints = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
        if (hints instanceof Map<?, ?> map) {
            g2.addRenderingHints(map);
        } else {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        return g2;
    }

    static String fit(String text, FontMetrics fm, int width) {
        if (fm.stringWidth(text) <= width) {
            return text;
        }
        String ellipsis = "…";
        int end = text.length();
        while (end > 0 && fm.stringWidth(text.substring(0, end) + ellipsis) > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + ellipsis;
    }

    static final class Chip extends JToggleButton {
        private static final int PAD = 11;
        private static final int DOT = 8;
        private static final int GAP = 6;

        private final String count;
        private final Color color;

        Chip(String label, long total, Color color) {
            super(label);
            this.count = String.format("%,d", total);
            this.color = color;
            setFont(getFont().deriveFont(Font.PLAIN));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(
                PAD + DOT + GAP + fm.stringWidth(getText()) + GAP + fm.stringWidth(count) + PAD,
                fm.getHeight() + 10);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            int w = getWidth();
            int h = getHeight();
            Color bg = getParent() != null ? getParent().getBackground() : getBackground();
            Color fg = getForeground();
            boolean on = isSelected();
            boolean hover = isEnabled() && getModel().isRollover();

            RoundRectangle2D pill = new RoundRectangle2D.Float(0.75f, 0.75f, w - 1.5f, h - 1.5f, h - 1.5f, h - 1.5f);
            if (on) {
                g2.setColor(mix(color, bg, hover ? 0.74 : 0.82));
                g2.fill(pill);
                g2.setColor(mix(color, bg, 0.35));
            } else {
                if (hover) {
                    g2.setColor(mix(fg, bg, 0.93));
                    g2.fill(pill);
                }
                g2.setColor(mix(fg, bg, isEnabled() ? 0.72 : 0.86));
            }
            if (isFocusOwner()) {
                g2.setColor(ACCENT);
                g2.setStroke(new BasicStroke(1.5f));
            }
            g2.draw(pill);
            g2.setStroke(new BasicStroke(1f));

            Ellipse2D dot = new Ellipse2D.Float(PAD, (h - DOT) / 2f, DOT, DOT);
            if (on) {
                g2.setColor(color);
                g2.fill(dot);
            } else {
                g2.setColor(mix(fg, bg, isEnabled() ? 0.55 : 0.8));
                g2.draw(dot);
            }

            FontMetrics fm = g2.getFontMetrics(getFont());
            int baseline = (h - fm.getHeight()) / 2 + fm.getAscent();
            int x = PAD + DOT + GAP;
            g2.setFont(getFont());
            g2.setColor(!isEnabled() ? mix(fg, bg, 0.7) : on ? fg : mix(fg, bg, 0.3));
            g2.drawString(getText(), x, baseline);
            g2.setColor(mix(fg, bg, isEnabled() ? 0.5 : 0.75));
            g2.drawString(count, x + fm.stringWidth(getText()) + GAP, baseline);
            g2.dispose();
        }
    }

    static final class SearchField extends JPanel {
        final JosmTextField field = new JosmTextField(20);

        SearchField(String hint) {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(7, 32, 7, 12));
            field.setHint(hint);
            field.setOpaque(false);
            field.setBorder(BorderFactory.createEmptyBorder());
            field.addFocusListener(new FocusListener() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    field.requestFocusInWindow();
                }
            });
            setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            add(field);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            int w = getWidth();
            int h = getHeight();
            Color bg = field.getBackground();
            Color fg = field.getForeground();
            boolean focused = field.isFocusOwner();

            RoundRectangle2D box = new RoundRectangle2D.Float(0.75f, 0.75f, w - 1.5f, h - 1.5f, 10, 10);
            g2.setColor(bg);
            g2.fill(box);
            g2.setColor(focused ? ACCENT : mix(fg, bg, 0.72));
            g2.setStroke(new BasicStroke(focused ? 1.5f : 1f));
            g2.draw(box);

            g2.setColor(mix(fg, bg, focused ? 0.3 : 0.5));
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            float cy = h / 2f - 1;
            g2.draw(new Ellipse2D.Float(11, cy - 5, 9, 9));
            g2.draw(new Line2D.Float(19, cy + 3, 22.5f, cy + 6.5f));
            g2.dispose();
        }
    }

    static final class SourceList extends JList<Source> {
        private int hover = -1;

        SourceList(ListModel<Source> model) {
            super(model);
            Font title = getFont().deriveFont(Font.BOLD);
            Font detail = getFont().deriveFont(Font.PLAIN, getFont().getSize2D() - 1f);
            setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            setCellRenderer(new SourceRow(title, detail));
            setFixedCellHeight(getFontMetrics(title).getHeight() + getFontMetrics(detail).getHeight() + 18);
            setFixedCellWidth(200);

            MouseAdapter tracker = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    hover(e.getPoint());
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    hover(e.getPoint());
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover(null);
                }
            };
            addMouseListener(tracker);
            addMouseMotionListener(tracker);
        }

        private void hover(Point point) {
            int index = point == null ? -1 : locationToIndex(point);
            if (index >= 0 && !getCellBounds(index, index).contains(point)) {
                index = -1;
            }
            if (index == hover) {
                return;
            }
            int previous = hover;
            hover = index;
            for (int i : new int[] {previous, index}) {
                Rectangle bounds = i >= 0 && i < getModel().getSize() ? getCellBounds(i, i) : null;
                if (bounds != null) {
                    repaint(bounds);
                }
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getModel().getSize() > 0) {
                return;
            }
            Graphics2D g2 = smooth(g);
            String text = tr("No sources match");
            FontMetrics fm = g2.getFontMetrics(getFont());
            Rectangle visible = getVisibleRect();
            g2.setFont(getFont());
            g2.setColor(mix(getForeground(), getBackground(), 0.5));
            g2.drawString(text,
                visible.x + (visible.width - fm.stringWidth(text)) / 2,
                visible.y + (visible.height - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    private static final class SourceRow extends JComponent implements ListCellRenderer<Source> {
        private static final int INSET = 16;

        private final Font title;
        private final Font detail;
        private Source source;
        private boolean selected;
        private boolean hovered;
        private boolean last;
        private Color bg;
        private Color fg;

        SourceRow(Font title, Font detail) {
            this.title = title;
            this.detail = detail;
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Source> list, Source value, int index,
                boolean selected, boolean focused) {
            this.source = value;
            this.selected = selected;
            this.hovered = list instanceof SourceList sources && sources.hover == index;
            this.last = index == list.getModel().getSize() - 1;
            this.bg = list.getBackground();
            this.fg = list.getForeground();
            return this;
        }

        private String details() {
            List<String> parts = new ArrayList<>();
            if (!source.name().isBlank()) {
                parts.add(source.name());
            }
            if (!source.updatedDate().isBlank()) {
                parts.add(tr("Updated {0}", source.updatedDate()));
            }
            parts.add(source.sizeText());
            return String.join("  ·  ", parts);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            int w = getWidth();
            int h = getHeight();

            g2.setColor(bg);
            g2.fillRect(0, 0, w, h);
            if (selected || hovered) {
                g2.setColor(selected ? mix(ACCENT, bg, 0.82) : mix(fg, bg, 0.95));
                g2.fill(new RoundRectangle2D.Float(5, 2, w - 10, h - 4, 10, 10));
            } else if (!last) {
                g2.setColor(mix(fg, bg, 0.92));
                g2.fillRect(INSET, h - 1, w - INSET * 2, 1);
            }

            Color tint = color(source.layer());
            String badge = tr(source.layer().label());
            FontMetrics detailFm = g2.getFontMetrics(detail);
            int badgeW = detailFm.stringWidth(badge) + 18;
            int badgeH = detailFm.getHeight() + 4;
            int badgeX = w - INSET - badgeW;
            int badgeY = (h - badgeH) / 2;
            g2.setColor(mix(tint, bg, selected ? 0.68 : 0.84));
            g2.fill(new RoundRectangle2D.Float(badgeX, badgeY, badgeW, badgeH, badgeH, badgeH));
            g2.setFont(detail);
            g2.setColor(mix(tint, fg, 0.45));
            g2.drawString(badge, badgeX + 9, badgeY + 2 + detailFm.getAscent());

            FontMetrics titleFm = g2.getFontMetrics(title);
            int width = badgeX - INSET - 12;
            int top = (h - titleFm.getHeight() - detailFm.getHeight() - 2) / 2;
            g2.setFont(title);
            g2.setColor(fg);
            g2.drawString(fit(source.source(), titleFm, width), INSET, top + titleFm.getAscent());
            g2.setFont(detail);
            g2.setColor(mix(fg, bg, selected ? 0.35 : 0.45));
            g2.drawString(fit(details(), detailFm, width), INSET,
                top + titleFm.getHeight() + 2 + detailFm.getAscent());
            g2.dispose();
        }
    }
}
