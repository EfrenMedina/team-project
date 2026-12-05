package view;

import interfaceadapter.realizedgains.RealizedGainsState;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;
import view.ui.Formatters;

/**
 * The "Realized gain by symbol" chart of wireframe 10: one horizontal bar per ticker, green to
 * the right of the zero line for a net gain and red to the left for a net loss. Every bar is
 * labelled with its signed amount, so the chart doesn't rely on colour alone.
 */
class GainBarChart extends JComponent {

  /** Height of one bar's row. */
  static final int ROW_HEIGHT = 34;

  private static final int BAR_HEIGHT = 20;
  private static final int TICKER_WIDTH = 80;
  private static final int LABEL_ROOM = 90;

  private List<RealizedGainsState.Bar> bars = List.of();

  GainBarChart() {
    setOpaque(false);
    setFont(Theme.font(13, false));
  }

  /**
   * Replaces the bars and redraws.
   *
   * @param newBars one per ticker, in the order to draw them
   */
  void setBars(List<RealizedGainsState.Bar> newBars) {
    bars = List.copyOf(newBars);
    getAccessibleContext().setAccessibleDescription(describe(bars));
    revalidate();
    repaint();
  }

  @Override
  public AccessibleContext getAccessibleContext() {
    if (accessibleContext == null) {
      accessibleContext = new AccessibleJComponent() {
        @Override
        public AccessibleRole getAccessibleRole() {
          return AccessibleRole.PANEL;
        }
      };
      accessibleContext.setAccessibleName("Realized gain by symbol");
    }
    return accessibleContext;
  }

  /** The bars on show, for tests. */
  List<RealizedGainsState.Bar> getBars() {
    return bars;
  }

  /** Reads the chart out for screen readers, for example "AMZN +$62.30, TSLA −$27.60". */
  static String describe(List<RealizedGainsState.Bar> bars) {
    StringBuilder text = new StringBuilder();
    for (RealizedGainsState.Bar bar : bars) {
      if (text.length() > 0) {
        text.append(", ");
      }
      text.append(bar.ticker()).append(' ').append(Formatters.signedMoney(bar.gainCents()));
    }
    return text.toString();
  }

  @Override
  public Dimension getPreferredSize() {
    return new Dimension(400, Math.max(1, bars.size()) * ROW_HEIGHT);
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    if (bars.isEmpty()) {
      return;
    }
    Graphics2D g = (Graphics2D) graphics.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    final FontMetrics metrics = g.getFontMetrics(getFont());

    long maxGain = 0;
    long maxLoss = 0;
    for (RealizedGainsState.Bar bar : bars) {
      maxGain = Math.max(maxGain, bar.gainCents());
      maxLoss = Math.max(maxLoss, -bar.gainCents());
    }
    int plotLeft = TICKER_WIDTH + (maxLoss > 0 ? LABEL_ROOM : 0);
    int plotRight = getWidth() - (maxGain > 0 ? LABEL_ROOM : 0);
    int plotWidth = Math.max(0, plotRight - plotLeft);
    long span = Math.max(1, maxGain + maxLoss);
    int zeroX = plotLeft + (int) (plotWidth * maxLoss / span);

    g.setColor(Theme.BORDER);
    g.drawLine(zeroX, 0, zeroX, bars.size() * ROW_HEIGHT);

    for (int i = 0; i < bars.size(); i++) {
      RealizedGainsState.Bar bar = bars.get(i);
      int top = i * ROW_HEIGHT + (ROW_HEIGHT - BAR_HEIGHT) / 2;
      int baseline = top + (BAR_HEIGHT + metrics.getAscent() - metrics.getDescent()) / 2;
      g.setFont(Theme.font(13, true));
      g.setColor(Theme.TEXT);
      g.drawString(bar.ticker(), 0, baseline);

      g.setFont(getFont());
      int length = (int) (plotWidth * Math.abs(bar.gainCents()) / span);
      String amount = Formatters.signedMoney(bar.gainCents());
      if (bar.gainCents() >= 0) {
        g.setColor(Theme.UP);
        g.fillRect(zeroX, top, length, BAR_HEIGHT);
        g.drawString(amount, zeroX + length + 8, baseline);
      } else {
        g.setColor(Theme.DOWN);
        g.fillRect(zeroX - length, top, length, BAR_HEIGHT);
        g.drawString(amount, zeroX - length - 8 - metrics.stringWidth(amount), baseline);
      }
    }
    g.dispose();
  }
}
