package app;

import dataaccess.DatabaseException;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import view.Theme;

/** Starts the Paper Trading App. */
public class Main {

  private static final String NO_KEYS_MESSAGE =
      "Real data mode needs both a Finnhub and a Twelve Data API key, so prices come from the "
          + "recorded data instead.\nAdd the keys to config.properties (see "
          + "config.example.properties) and restart.";

  /**
   * Builds the window and shows it.
   *
   * @param args unused; use {@code -Ddata.mode=real} or {@code config.properties} for settings
   */
  public static void main(String[] args) {
    AppConfig config = AppConfig.load();
    Theme.install();
    SwingUtilities.invokeLater(() -> start(config));
  }

  private static void start(AppConfig config) {
    try {
      JFrame app =
          new AppBuilder(config)
              .addLoginView()
              .addDashboardView()
              .addSearchView()
              .addStockDetailView()
              .addTradeTicketView()
              .addPortfolioView()
              .addTradeHistoryView()
              .addRealizedGainsView()
              .addSearchUseCase()
              .addViewStockUseCase()
              .addSignupUseCase()
              .addLoginUseCase()
              .addBuyUseCase()
              .addSellUseCase()
              .addTradeHistoryUseCase()
              .addPortfolioUseCase()
              .addRealizedGainsUseCase()
              .addLogoutUseCase()
              .build();
      app.setVisible(true);
      if (config.dataMode() == AppConfig.DataMode.REAL && !config.hasApiKeys()) {
        JOptionPane.showMessageDialog(app, NO_KEYS_MESSAGE, "Using recorded stock data",
            JOptionPane.WARNING_MESSAGE);
      }
    } catch (DatabaseException e) {
      e.printStackTrace();
      JOptionPane.showMessageDialog(
          null, e.getMessage(), "The app could not start", JOptionPane.ERROR_MESSAGE);
    }
  }
}
