package app;

import dataaccess.FakeStockDataGateway;
import dataaccess.InMemorySessionHolder;
import dataaccess.InMemoryUserDataAccessObject;
import dataaccess.Pbkdf2PasswordHasher;
import entity.UuidIdGenerator;
import interfaceadapter.ClearedOnLogout;
import interfaceadapter.LoggedInViewModel;
import interfaceadapter.ViewManagerModel;
import interfaceadapter.ViewNames;
import interfaceadapter.buy.BuyController;
import interfaceadapter.buy.BuyPresenter;
import interfaceadapter.buy.BuyViewModel;
import interfaceadapter.login.LoginController;
import interfaceadapter.login.LoginPresenter;
import interfaceadapter.login.LoginViewModel;
import interfaceadapter.logout.LogoutController;
import interfaceadapter.logout.LogoutPresenter;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.signup.SignupController;
import interfaceadapter.signup.SignupPresenter;
import interfaceadapter.signup.SignupViewModel;
import interfaceadapter.tradehistory.TradeHistoryController;
import interfaceadapter.tradehistory.TradeHistoryPresenter;
import interfaceadapter.tradehistory.TradeHistoryViewModel;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.time.Clock;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import usecase.buy.BuyInteractor;
import usecase.login.AfterLoginStep;
import usecase.login.LoginInteractor;
import usecase.logout.LogoutInteractor;
import usecase.shared.PasswordHasher;
import usecase.shared.StockDataGateway;
import usecase.signup.SignupInteractor;
import usecase.tradehistory.TradeHistoryInteractor;
import view.DashboardView;
import view.LoginView;
import view.NavLink;
import view.PlaceholderView;
import view.ShellView;
import view.SidebarItem;
import view.TabBar;
import view.Theme;
import view.TradeHistoryView;
import view.TradeTicketView;
import view.ViewManager;

/**
 * Builds the app window and wires every feature together.
 *
 * <p>Each feature owns two methods here and touches nothing else:
 *
 * <ul>
 *   <li>{@code addXView()} creates the feature's view model and view, and adds the view as a card.
 *       Screens after login go through {@link #addScreen}, which puts the sidebar around them.
 *   <li>{@code addXUseCase()} creates the interactor, presenter and controller, and hands the
 *       controller to the view. Add it when the feature gets its first use case, then call it from
 *       {@link Main} after the views.
 * </ul>
 *
 * <p>Pick data sources from {@link #config} in your {@code addXUseCase()}, so one setting switches
 * the whole app between fakes and the real thing:
 *
 * <pre>{@code
 * XDataAccessInterface dao = config.dataMode() == AppConfig.DataMode.REAL
 *     ? new SqliteXDataAccessObject(...)
 *     : new InMemoryXDataAccessObject();
 * }</pre>
 *
 * <p>Until a feature is built, its {@code addXView()} adds a {@link PlaceholderView} with links
 * that follow {@code docs/wireframes/00-navigation-map.svg}.
 */
public class AppBuilder {

  private static final String TITLE = "Paper Trading App";
  private static final Dimension WINDOW_SIZE = new Dimension(1280, 800);

  private final JPanel cardPanel = new JPanel();
  private final CardLayout cardLayout = new CardLayout();
  private final ViewManagerModel viewManagerModel = new ViewManagerModel();
  private final NavigationController navigation = new NavigationController(viewManagerModel);
  private final AppConfig config;

  // ---- Shared by sign-up, login and logout (US-01, US-02) ----

  /** Who is logged in, shown in every sidebar. */
  private final LoggedInViewModel loggedInViewModel = new LoggedInViewModel();
  private final LoginViewModel loginViewModel = new LoginViewModel();
  private final SignupViewModel signupViewModel = new SignupViewModel();

  /**
   * Users, accounts and opening deposits. In memory in both data modes until SCRUM-36 adds the
   * SQLite version, so accounts don't survive closing the app yet.
   */
  private final InMemoryUserDataAccessObject userDataAccess = new InMemoryUserDataAccessObject();
  private final InMemorySessionHolder sessionHolder = new InMemorySessionHolder();
  private final PasswordHasher passwordHasher = new Pbkdf2PasswordHasher();
  private LoginView loginView;

  /** Set by {@link #addLogoutUseCase}; until then "Log out" does nothing. */
  private LogoutController logoutController;

  // ---- Buy (US-05) ----

  private final BuyViewModel buyViewModel = new BuyViewModel();

  /** The only stock data source so far; the real API gateway replaces it in its own ticket. */
  private final StockDataGateway stockData = new FakeStockDataGateway();

  private TradeTicketView tradeTicketView;

  // ---- Trade history (US-08) ----

  /** The Trade history screen's state. Trades are read from {@link #userDataAccess}. */
  private final TradeHistoryViewModel tradeHistoryViewModel = new TradeHistoryViewModel();

  private TradeHistoryView tradeHistoryView;

  /**
   * Starts an empty app.
   *
   * @param config start-up settings, including which data sources to use
   */
  public AppBuilder(AppConfig config) {
    this.config = config;
    cardPanel.setLayout(cardLayout);
    cardPanel.setBackground(Theme.BACKGROUND);
    new ViewManager(cardPanel, cardLayout, viewManagerModel);
  }

  // ---- 01 Login / Sign up (US-01, US-02) ----

  /** Adds the login and sign-up screen. */
  public AppBuilder addLoginView() {
    loginView = new LoginView(loginViewModel, signupViewModel);
    cardPanel.add(loginView, ViewNames.LOGIN);
    return this;
  }

  /**
   * Connects the Sign-up form to the sign-up use case. A new user is logged in and taken to
   * the Dashboard.
   *
   * @return this builder
   * @throws IllegalStateException if {@link #addLoginView} hasn't been called
   */
  public AppBuilder addSignupUseCase() {
    SignupPresenter presenter =
        new SignupPresenter(signupViewModel, loggedInViewModel, viewManagerModel);
    SignupInteractor interactor = new SignupInteractor(
        userDataAccess, presenter, passwordHasher, new UuidIdGenerator(), Clock.systemUTC(),
        sessionHolder);
    requireLoginView().setSignupController(new SignupController(interactor));
    return this;
  }

  /**
   * Connects the Log-in form to the login use case. A user who logs in is taken to the
   * Dashboard.
   *
   * @return this builder
   * @throws IllegalStateException if {@link #addLoginView} hasn't been called
   */
  public AppBuilder addLoginUseCase() {
    LoginPresenter presenter =
        new LoginPresenter(loginViewModel, loggedInViewModel, viewManagerModel);
    // SCRUM-41 replaces NONE with the open-order check.
    LoginInteractor interactor = new LoginInteractor(
        userDataAccess, presenter, passwordHasher, sessionHolder, AfterLoginStep.NONE);
    requireLoginView().setLoginController(new LoginController(interactor));
    return this;
  }

  /**
   * Connects every sidebar's "Log out" to the logout use case, which clears the user's data
   * from the screens and goes back to Login.
   *
   * @return this builder
   */
  public AppBuilder addLogoutUseCase() {
    // Add each new view model that holds user data to this list.
    List<ClearedOnLogout> screensToClear =
        List.of(
            loggedInViewModel, loginViewModel, signupViewModel, buyViewModel,
            tradeHistoryViewModel);
    LogoutPresenter presenter = new LogoutPresenter(screensToClear, viewManagerModel);
    logoutController = new LogoutController(new LogoutInteractor(sessionHolder, presenter));
    return this;
  }

  private LoginView requireLoginView() {
    if (loginView == null) {
      throw new IllegalStateException("Call addLoginView() before adding its use cases");
    }
    return loginView;
  }

  /** Runs the logout use case, if it has been added. Used by every sidebar's "Log out". */
  private void logOut() {
    if (logoutController != null) {
      logoutController.execute();
    }
  }

  // ---- 02 Dashboard + watchlist (US-09) ----

  /** Adds the dashboard. */
  public AppBuilder addDashboardView() {
    return addScreen(ViewNames.DASHBOARD, SidebarItem.DASHBOARD, new DashboardView(navigation));
  }

  // ---- 03 Search (US-03) ----

  /** Adds the stock search screen. */
  public AppBuilder addSearchView() {
    return addScreen(
        ViewNames.SEARCH,
        SidebarItem.SEARCH,
        new PlaceholderView(
            "Search",
            null,
            "US-03",
            "03-search.svg",
            navigation,
            List.of(new NavLink("Pick a result", ViewNames.STOCK_DETAIL, true))));
  }

  // ---- 04 Stock detail (US-04) ----

  /** Adds the stock detail screen. */
  public AppBuilder addStockDetailView() {
    return addScreen(
        ViewNames.STOCK_DETAIL,
        SidebarItem.SEARCH,
        new PlaceholderView(
            "Stock detail",
            null,
            "US-04",
            "04-stock-detail.svg",
            navigation,
            List.of(
                new NavLink("Buy", ViewNames.TRADE_TICKET, true),
                new NavLink("Sell", ViewNames.TRADE_TICKET))));
  }

  // ---- 05 Trade ticket (US-05, US-06, US-10) ----

  /**
   * Adds the trade ticket. It buys at the market price (US-05); selling (US-06) and limit
   * orders (US-10) are added to it by their own tickets. Each time the ticket is opened it
   * gets a new order id.
   */
  public AppBuilder addTradeTicketView() {
    tradeTicketView = new TradeTicketView(buyViewModel, navigation);
    viewManagerModel.addPropertyChangeListener(event -> {
      if (ViewNames.TRADE_TICKET.equals(viewManagerModel.getState())) {
        tradeTicketView.open();
      }
    });
    return addScreen(ViewNames.TRADE_TICKET, SidebarItem.SEARCH, tradeTicketView);
  }

  /**
   * Connects the trade ticket's "Buy" button to the buy use case. Call after
   * {@link #addTradeTicketView()}.
   *
   * @return this builder
   * @throws IllegalStateException if the trade ticket hasn't been added
   */
  public AppBuilder addBuyUseCase() {
    if (tradeTicketView == null) {
      throw new IllegalStateException("Call addTradeTicketView() before addBuyUseCase()");
    }
    BuyPresenter presenter = new BuyPresenter(buyViewModel);
    BuyInteractor interactor = new BuyInteractor(
        userDataAccess, presenter, stockData, sessionHolder, new UuidIdGenerator(),
        Clock.systemUTC());
    tradeTicketView.setBuyController(new BuyController(interactor));
    return this;
  }

  // ---- 06 Open orders (US-10) ----

  /** Adds the open limit orders screen. */
  public AppBuilder addOpenOrdersView() {
    return addScreen(
        ViewNames.OPEN_ORDERS,
        SidebarItem.ORDERS,
        new PlaceholderView(
            "Open orders", null, "US-10", "06-open-orders.svg", navigation, List.of()));
  }

  // ---- 07 Portfolio (US-07) ----

  /** Adds the portfolio screen. */
  public AppBuilder addPortfolioView() {
    return addScreen(
        ViewNames.PORTFOLIO,
        SidebarItem.PORTFOLIO,
        new PlaceholderView(
            "Portfolio",
            null,
            "US-07",
            "07-portfolio.svg",
            navigation,
            List.of(new NavLink("Click a holding", ViewNames.STOCK_DETAIL))));
  }

  // ---- 08 Trade history (US-08) ----

  /** Adds the trade history screen. Each time it's opened it loads the trades again. */
  public AppBuilder addTradeHistoryView() {
    tradeHistoryView = new TradeHistoryView(tradeHistoryViewModel);
    viewManagerModel.addPropertyChangeListener(event -> {
      if (ViewNames.TRADE_HISTORY.equals(viewManagerModel.getState())) {
        tradeHistoryView.open();
      }
    });
    return addScreen(ViewNames.TRADE_HISTORY, SidebarItem.HISTORY, tradeHistoryView);
  }

  /**
   * Connects the Trade history screen to the trade history use case. It reads the trades the
   * buy use case saved, from the same store. Call after {@link #addTradeHistoryView()}.
   *
   * @return this builder
   * @throws IllegalStateException if the trade history screen hasn't been added
   */
  public AppBuilder addTradeHistoryUseCase() {
    if (tradeHistoryView == null) {
      throw new IllegalStateException(
          "Call addTradeHistoryView() before addTradeHistoryUseCase()");
    }
    TradeHistoryPresenter presenter = new TradeHistoryPresenter(tradeHistoryViewModel);
    TradeHistoryInteractor interactor =
        new TradeHistoryInteractor(userDataAccess, presenter, sessionHolder);
    tradeHistoryView.setController(new TradeHistoryController(interactor, presenter));
    return this;
  }

  // ---- 09 Account statement (US-11) ----

  /** Adds the account statement, the first tab under Statements. */
  public AppBuilder addAccountStatementView() {
    return addScreen(
        ViewNames.ACCOUNT_STATEMENT,
        SidebarItem.STATEMENTS,
        new PlaceholderView(
            "Statements",
            statementTabs(ViewNames.ACCOUNT_STATEMENT),
            "US-11",
            "09-account-statement.svg",
            navigation,
            List.of()));
  }

  // ---- 10 Realized gains (US-12) ----

  /** Adds the realized gains report, the second tab under Statements. */
  public AppBuilder addRealizedGainsView() {
    return addScreen(
        ViewNames.REALIZED_GAINS,
        SidebarItem.STATEMENTS,
        new PlaceholderView(
            "Statements",
            statementTabs(ViewNames.REALIZED_GAINS),
            "US-12",
            "10-realized-gains.svg",
            navigation,
            List.of()));
  }

  // ---- Build ----

  /**
   * Creates the window, showing the login screen first.
   *
   * @return the app window, not yet visible
   */
  public JFrame build() {
    String title = config.dataMode() == AppConfig.DataMode.FAKE ? TITLE + " (fake data)" : TITLE;
    JFrame frame = new JFrame(title);
    frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    frame.add(cardPanel);
    frame.setSize(WINDOW_SIZE);
    frame.setMinimumSize(new Dimension(1100, 720));
    frame.setLocationRelativeTo(null);
    showFirstScreen();
    return frame;
  }

  /** Switches to the login screen. Split out of {@link #build()} so tests can run headless. */
  void showFirstScreen() {
    navigation.navigateTo(ViewNames.LOGIN);
  }

  JPanel getCardPanel() {
    return cardPanel;
  }

  ViewManagerModel getViewManagerModel() {
    return viewManagerModel;
  }

  // ---- Helpers ----

  /**
   * Adds a screen that appears after login, with the sidebar around it.
   *
   * @param viewName the card name, from {@link ViewNames}
   * @param selected the sidebar item to highlight while this screen is showing
   * @param content the screen's own view
   * @return this builder
   */
  private AppBuilder addScreen(String viewName, SidebarItem selected, JComponent content) {
    cardPanel.add(
        new ShellView(viewName, selected, navigation, loggedInViewModel, this::logOut, content),
        viewName);
    return this;
  }

  private TabBar statementTabs(String selected) {
    return new TabBar(
        List.of(
            new NavLink("Account statement", ViewNames.ACCOUNT_STATEMENT),
            new NavLink("Realized gains", ViewNames.REALIZED_GAINS)),
        selected,
        navigation);
  }
}
