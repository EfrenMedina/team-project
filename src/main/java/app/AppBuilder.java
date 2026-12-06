package app;

import dataaccess.FakeStockDataGateway;
import dataaccess.InMemorySessionHolder;
import dataaccess.InMemoryStockDataGateway;
import dataaccess.InMemoryUserDataAccessObject;
import dataaccess.Pbkdf2PasswordHasher;
import dataaccess.RealStockDataGateway;
import dataaccess.SqliteDatabase;
import dataaccess.SqliteTradingDataAccessObject;
import dataaccess.SqliteUserDataAccessObject;
import dataaccess.SqliteWatchlistDataAccessObject;
import entity.CommissionPolicy;
import entity.FlatFeeCommission;
import entity.Money;
import entity.UuidIdGenerator;
import entity.ZeroCommission;
import interfaceadapter.ClearedOnLogout;
import interfaceadapter.LoggedInViewModel;
import interfaceadapter.ViewManagerModel;
import interfaceadapter.ViewNames;
import interfaceadapter.buy.BuyController;
import interfaceadapter.buy.BuyPresenter;
import interfaceadapter.buy.BuyViewModel;
import interfaceadapter.buy.PreviewBuyController;
import interfaceadapter.login.LoginController;
import interfaceadapter.login.LoginPresenter;
import interfaceadapter.login.LoginViewModel;
import interfaceadapter.logout.LogoutController;
import interfaceadapter.logout.LogoutPresenter;
import interfaceadapter.navigation.NavigationController;
import interfaceadapter.portfolio.PortfolioController;
import interfaceadapter.portfolio.PortfolioPresenter;
import interfaceadapter.portfolio.PortfolioViewModel;
import interfaceadapter.realizedgains.RealizedGainsController;
import interfaceadapter.realizedgains.RealizedGainsPresenter;
import interfaceadapter.realizedgains.RealizedGainsViewModel;
import interfaceadapter.search.SearchController;
import interfaceadapter.search.SearchPresenter;
import interfaceadapter.search.SearchViewModel;
import interfaceadapter.sell.SellController;
import interfaceadapter.sell.SellPresenter;
import interfaceadapter.sell.SellViewModel;
import interfaceadapter.signup.SignupController;
import interfaceadapter.signup.SignupPresenter;
import interfaceadapter.signup.SignupViewModel;
import interfaceadapter.tradehistory.TradeHistoryController;
import interfaceadapter.tradehistory.TradeHistoryPresenter;
import interfaceadapter.tradehistory.TradeHistoryViewModel;
import interfaceadapter.viewstock.TradeTicketOpener;
import interfaceadapter.viewstock.ViewStockController;
import interfaceadapter.viewstock.ViewStockPresenter;
import interfaceadapter.viewstock.ViewStockViewModel;
import interfaceadapter.watchlist.WatchlistController;
import interfaceadapter.watchlist.WatchlistPresenter;
import interfaceadapter.watchlist.WatchlistViewModel;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.Timer;
import usecase.buy.BuyDataAccessInterface;
import usecase.buy.BuyInteractor;
import usecase.buy.PreviewBuyInteractor;
import usecase.login.LoginInteractor;
import usecase.login.LoginUserDataAccessInterface;
import usecase.logout.LogoutInteractor;
import usecase.portfolio.PortfolioDataAccessInterface;
import usecase.portfolio.PortfolioInteractor;
import usecase.realizedgains.RealizedGainsDataAccessInterface;
import usecase.realizedgains.RealizedGainsInteractor;
import usecase.search.SearchInputBoundary;
import usecase.search.SearchInteractor;
import usecase.search.SearchOutputBoundary;
import usecase.sell.SellDataAccessInterface;
import usecase.sell.SellInteractor;
import usecase.shared.PasswordHasher;
import usecase.shared.StockDataGateway;
import usecase.signup.SignupInteractor;
import usecase.signup.SignupUserDataAccessInterface;
import usecase.tradehistory.TradeHistoryDataAccessInterface;
import usecase.tradehistory.TradeHistoryInteractor;
import usecase.viewstock.ViewStockInteractor;
import usecase.watchlist.AddToWatchlistInteractor;
import usecase.watchlist.ListWatchlistInteractor;
import usecase.watchlist.RemoveFromWatchlistInteractor;
import usecase.watchlist.WatchlistDataAccessInterface;
import view.DashboardView;
import view.LoginView;
import view.PlaceholderView;
import view.PortfolioView;
import view.RealizedGainsView;
import view.SearchView;
import view.ShellView;
import view.SidebarItem;
import view.StockDetailView;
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
 * <p>The constructor picks every data store from {@link AppConfig#dataMode()}, so one setting
 * switches the whole app between fake data (in-memory accounts, recorded stock data) and real
 * data (SQLite, live stock data from Finnhub and Twelve Data). If your feature has a new data
 * access interface, add a field for it and set it in both branches there.
 *
 * <p>Until a feature is built, its {@code addXView()} adds a {@link PlaceholderView} with links
 * that follow {@code docs/wireframes/00-navigation-map.svg}.
 */
public class AppBuilder {

  private static final String TITLE = "Paper Trading App";
  private static final Path DATABASE_FILE = Path.of("data", "papertrade.db");
  private static final Dimension WINDOW_SIZE = new Dimension(1280, 800);

  /** The US market's time zone, which decides which day "today" is for stock data. */
  private static final ZoneId MARKET_ZONE = ZoneId.of("America/New_York");

  private final JPanel cardPanel = new JPanel();
  private final CardLayout cardLayout = new CardLayout();
  private final ViewManagerModel viewManagerModel = new ViewManagerModel();
  private final NavigationController navigation = new NavigationController(viewManagerModel);
  private final AppConfig config;

  private final SearchViewModel searchViewModel = new SearchViewModel();
  private SearchView searchView;

  // ---- Data stores, picked by the constructor ----

  private final SignupUserDataAccessInterface signupDataAccess;
  private final LoginUserDataAccessInterface loginDataAccess;
  private final BuyDataAccessInterface buyDataAccess;
  private final SellDataAccessInterface sellDataAccess;
  private final TradeHistoryDataAccessInterface tradeHistoryDataAccess;
  private final PortfolioDataAccessInterface portfolioDataAccess;
  private final RealizedGainsDataAccessInterface realizedGainsDataAccess;
  private final WatchlistDataAccessInterface watchlistDataAccess;

  /**
   * Where every feature gets stock data: the live services in real mode with both API keys, else
   * the recorded data.
   */
  private final StockDataGateway stockData;
  private final InMemoryStockDataGateway cache;

  /** Closes the data stores. */
  private final Runnable closeData;

  // ---- Shared by sign-up, login and logout (US-01, US-02) ----

  /** Who is logged in, shown in every sidebar. */
  private final LoggedInViewModel loggedInViewModel = new LoggedInViewModel();
  private final LoginViewModel loginViewModel = new LoginViewModel();
  private final SignupViewModel signupViewModel = new SignupViewModel();

  private final InMemorySessionHolder sessionHolder = new InMemorySessionHolder();
  private final PasswordHasher passwordHasher = new Pbkdf2PasswordHasher();
  private LoginView loginView;

  /** Set by {@link #addLogoutUseCase}; until then "Log out" does nothing. */
  private LogoutController logoutController;

  // ---- Commission (SCRUM-32) ----

  /**
   * The fee rule for every trade: buys, sells and order fills. The constructor picks it from
   * {@code commission.fee} in {@code config.properties}; see {@link #commissionPolicyFor}.
   */
  private final CommissionPolicy commissionPolicy;

  // ---- Buy (US-05) ----

  private final BuyViewModel buyViewModel = new BuyViewModel();

  // ---- Sell (US-06) ----

  private final SellViewModel sellViewModel = new SellViewModel();

  private TradeTicketView tradeTicketView;

  // ---- Stock detail (US-04) ----

  /**
   * Runs the Stock detail screen's use case calls off the Swing event thread. One daemon thread,
   * so requests run in order and it never keeps the app open.
   */
  private final ExecutorService useCaseExecutor =
      Executors.newSingleThreadExecutor(
          task -> {
            Thread thread = new Thread(task, "use-case");
            thread.setDaemon(true);
            return thread;
          });

  private final ViewStockViewModel viewStockViewModel = new ViewStockViewModel();

  private StockDetailView stockDetailView;

  // ---- Trade history (US-08) ----

  /** The Trade history screen's state. */
  private final TradeHistoryViewModel tradeHistoryViewModel = new TradeHistoryViewModel();

  private TradeHistoryView tradeHistoryView;

  // ---- Portfolio (US-07) ----

  /** The Portfolio screen's state. */
  private final PortfolioViewModel portfolioViewModel = new PortfolioViewModel();

  private PortfolioView portfolioView;
  // ---- Dashboard + watchlist (US-09) ----

  /**
   * How often the watchlist's prices are loaded again, in milliseconds. It matches how long
   * the stock data cache keeps a quote, so each refresh gets new prices.
   */
  static final int PRICE_REFRESH_INTERVAL_MS =
      (int) InMemoryStockDataGateway.QUOTE_TIME_TO_LIVE.toMillis();

  /** The watchlist's state, shared by the Dashboard and Stock detail. */
  private final WatchlistViewModel watchlistViewModel = new WatchlistViewModel();

  private DashboardView dashboardView;

  /** The price refresh; started by {@link #addWatchlistUseCase()}, stopped by {@link #close}. */
  private final Timer priceRefresh = new Timer(PRICE_REFRESH_INTERVAL_MS, e -> refreshPrices());

  // ---- Realized gains (US-12) ----

  /** The Realized gains screen's state. */
  private final RealizedGainsViewModel realizedGainsViewModel = new RealizedGainsViewModel();

  private RealizedGainsView realizedGainsView;

  /**
   * Starts an empty app.
   *
   * @param config start-up settings, including which data sources to use
   * @throws dataaccess.DatabaseException if the database is needed and can't be opened
   */
  public AppBuilder(AppConfig config) {
    this(config, DATABASE_FILE);
  }

  /**
   * Starts an empty app with its database in a given file, so tests don't touch the real one.
   *
   * @param config start-up settings, including which data sources to use
   * @param databaseFile where the database is kept; only used in {@code real} mode, where the
   *     stock data caches go in the same folder
   * @throws dataaccess.DatabaseException if the database is needed and can't be opened
   */
  AppBuilder(AppConfig config, Path databaseFile) {
    this.config = config;
    this.commissionPolicy = commissionPolicyFor(config.commissionFee());
    if (config.dataMode() == AppConfig.DataMode.REAL) {
      SqliteDatabase database = SqliteDatabase.openFile(databaseFile);
      SqliteUserDataAccessObject users = new SqliteUserDataAccessObject(database);
      SqliteTradingDataAccessObject trading = new SqliteTradingDataAccessObject(database);
      signupDataAccess = users;
      loginDataAccess = users;
      buyDataAccess = trading;
      sellDataAccess = trading;
      tradeHistoryDataAccess = trading;
      portfolioDataAccess = trading;
      realizedGainsDataAccess = trading;
      watchlistDataAccess = new SqliteWatchlistDataAccessObject(database);
      stockData = config.hasApiKeys()
          ? RealStockDataGateway.create(config.finnhubKey(), config.twelveDataKey(),
              Clock.system(MARKET_ZONE), databaseFile.toAbsolutePath().getParent())
          : new FakeStockDataGateway();
      closeData = database::close;
      cache = config.hasApiKeys()
              ? new InMemoryStockDataGateway(stockData, Clock.system(MARKET_ZONE))
              : null;
    } else {
      InMemoryUserDataAccessObject memory = new InMemoryUserDataAccessObject();
      signupDataAccess = memory;
      loginDataAccess = memory;
      buyDataAccess = memory;
      sellDataAccess = memory;
      tradeHistoryDataAccess = memory;
      portfolioDataAccess = memory;
      realizedGainsDataAccess = memory;
      watchlistDataAccess = memory;
      stockData = new FakeStockDataGateway();
      closeData = () -> { };
      cache = null;
    }
    cardPanel.setLayout(cardLayout);
    cardPanel.setBackground(Theme.BACKGROUND);
    new ViewManager(cardPanel, cardLayout, viewManagerModel);
  }

  /**
   * Picks the fee rule for a fee per trade: no commission for zero, else that flat fee.
   *
   * @param fee the fee per trade, from {@link AppConfig#commissionFee()}; zero or more
   * @return the policy every buy and sell uses
   */
  static CommissionPolicy commissionPolicyFor(Money fee) {
    return fee.isZero() ? new ZeroCommission() : new FlatFeeCommission(fee);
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
        signupDataAccess, presenter, passwordHasher, new UuidIdGenerator(), Clock.systemUTC(),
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
    LoginInteractor interactor =
        new LoginInteractor(loginDataAccess, presenter, passwordHasher, sessionHolder);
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
            loggedInViewModel, loginViewModel, signupViewModel, buyViewModel, sellViewModel,
            tradeHistoryViewModel, searchViewModel, viewStockViewModel, portfolioViewModel,
            realizedGainsViewModel, watchlistViewModel);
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

  /**
   * Adds the dashboard. Each time it opens it loads the watchlist and the portfolio summary
   * again, once {@link #addWatchlistUseCase()} and {@link #addPortfolioUseCase()} have
   * connected them.
   */
  public AppBuilder addDashboardView() {
    dashboardView = new DashboardView(navigation, watchlistViewModel, portfolioViewModel,
        this::openStock, Runnable::run);
    viewManagerModel.addPropertyChangeListener(event -> {
      if (ViewNames.DASHBOARD.equals(viewManagerModel.getState())) {
        dashboardView.refreshSummary();
        dashboardView.refreshWatchlist();
      }
    });
    return addScreen(ViewNames.DASHBOARD, SidebarItem.DASHBOARD, dashboardView);
  }

  /**
   * Connects the Dashboard's watchlist and Stock detail's "Add to watchlist" button to the
   * add, remove and list use cases, and starts the price refresh: every
   * {@link #PRICE_REFRESH_INTERVAL_MS} ms, while the Dashboard is on show, the watchlist is
   * loaded again with new prices. Call after {@link #addDashboardView()}, and after
   * {@link #addStockDetailView()} if Stock detail should have the button.
   *
   * @return this builder
   * @throws IllegalStateException if the dashboard hasn't been added
   */
  public AppBuilder addWatchlistUseCase() {
    if (dashboardView == null) {
      throw new IllegalStateException("Call addDashboardView() before addWatchlistUseCase()");
    }
    WatchlistPresenter presenter = new WatchlistPresenter(watchlistViewModel);
    WatchlistController controller = new WatchlistController(
        new AddToWatchlistInteractor(watchlistDataAccess, presenter, getStockData(),
            sessionHolder),
        new RemoveFromWatchlistInteractor(watchlistDataAccess, presenter, getStockData(),
            sessionHolder),
        new ListWatchlistInteractor(watchlistDataAccess, presenter, getStockData(),
            sessionHolder));
    dashboardView.setWatchlistController(controller);
    if (stockDetailView != null) {
      stockDetailView.setWatchlist(watchlistViewModel, controller);
    }
    priceRefresh.start();
    return this;
  }

  /**
   * Loads the watchlist with new prices if someone is logged in and the Dashboard is on show.
   * Run by the price refresh timer; package-private so tests can run one refresh.
   */
  void refreshPrices() {
    if (dashboardView != null
        && sessionHolder.currentUser().isPresent()
        && ViewNames.DASHBOARD.equals(viewManagerModel.getState())) {
      dashboardView.refreshSummary();
      dashboardView.refreshWatchlist();
    }
  }

  // ---- 03 Search (US-03) ----

  /** Adds the stock search screen. */
  public AppBuilder addSearchView() {
    searchView = new SearchView(searchViewModel, this::openStock);
    return addScreen(ViewNames.SEARCH, SidebarItem.SEARCH, searchView);
  }

  /** Connects the search screen to the search use case. Call after {@link #addSearchView()}. */
  public AppBuilder addSearchUseCase() {
    SearchOutputBoundary presenter = new SearchPresenter(searchViewModel);
    SearchInputBoundary interactor = new SearchInteractor(getStockData(), presenter);
    searchView.setSearchController(new SearchController(interactor));
    return this;
  }

  // ---- 04 Stock detail (US-04) ----

  /**
   * Adds the stock detail screen. Its Buy and Sell buttons open the trade ticket on that side,
   * with the ticker filled in.
   */
  public AppBuilder addStockDetailView() {
    stockDetailView = new StockDetailView(viewStockViewModel, Runnable::run);
    stockDetailView.setTradeTicketOpener(
        (ticker, action) -> {
          if (tradeTicketView != null) {
            tradeTicketView.setTicker(ticker);
          }
          chooseTicketSide(action == TradeTicketOpener.Action.SELL);
          navigation.navigateTo(ViewNames.TRADE_TICKET);
        });
    return addScreen(ViewNames.STOCK_DETAIL, SidebarItem.SEARCH, stockDetailView);
  }

  /**
   * Connects the stock detail screen to the view-stock use case. Call after {@link
   * #addStockDetailView()}.
   *
   * @return this builder
   * @throws IllegalStateException if the stock detail screen hasn't been added
   */
  public AppBuilder addViewStockUseCase() {
    if (stockDetailView == null) {
      throw new IllegalStateException(
          "Call addStockDetailView() before addViewStockUseCase()");
    }
    ViewStockInteractor interactor =
        new ViewStockInteractor(
            getStockData(), new ViewStockPresenter(viewStockViewModel), chartClock());
    stockDetailView.setViewStockController(new ViewStockController(interactor));
    return this;
  }

  /**
   * Loads a stock into the stock detail screen and switches to it, for a clicked search result.
   *
   * @param ticker the stock's ticker
   */
  private void openStock(String ticker) {
    if (stockDetailView != null) {
      stockDetailView.open(ticker);
    }
    navigation.navigateTo(ViewNames.STOCK_DETAIL);
  }

  /**
   * The clock the chart's ranges count back from. The fake's recorded history stops at {@link
   * FakeStockDataGateway#LAST_RECORDED_DAY}, so "today" is that day, or the 1M, 6M and 1Y
   * charts would come back partly or entirely empty (see the README). Real data mode uses the
   * real clock, in the market's time zone like the rest of the app.
   */
  private Clock chartClock() {
    if (config.dataMode() == AppConfig.DataMode.FAKE) {
      return Clock.fixed(
          FakeStockDataGateway.LAST_RECORDED_DAY.atStartOfDay(ZoneOffset.UTC).toInstant(),
          ZoneOffset.UTC);
    }
    return Clock.system(MARKET_ZONE);
  }

  /**
   * Opens an empty trade ticket on the Buy side, for the Ctrl+T (Cmd+T) shortcut, so it never
   * shows the stock, shares or side left over from an earlier order. Does nothing without a
   * ticket.
   */
  private void openNewTradeTicket() {
    if (tradeTicketView == null) {
      return;
    }
    tradeTicketView.setTicker("");
    chooseTicketSide(false);
    navigation.navigateTo(ViewNames.TRADE_TICKET);
  }

  /**
   * Puts the trade ticket on its Buy or Sell side before it opens, so each button opens the
   * side it names. Does nothing if the ticket hasn't been added.
   */
  private void chooseTicketSide(boolean selling) {
    if (tradeTicketView != null) {
      tradeTicketView.setSelling(selling);
    }
  }

  // ---- 05 Trade ticket (US-05, US-06) ----

  /**
   * Adds the trade ticket. It buys (US-05) and sells (US-06) at the market price. Each time
   * the ticket is opened it gets a new order id.
   */
  public AppBuilder addTradeTicketView() {
    tradeTicketView = new TradeTicketView(buyViewModel, sellViewModel, navigation);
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
        buyDataAccess, presenter, getStockData(), sessionHolder, new UuidIdGenerator(),
        Clock.systemUTC(), commissionPolicy);
    tradeTicketView.setBuyController(new BuyController(interactor));
    PreviewBuyInteractor previewInteractor =
        new PreviewBuyInteractor(getStockData(), commissionPolicy, presenter);
    tradeTicketView.setPreviewController(new PreviewBuyController(previewInteractor));
    return this;
  }

  /**
   * Connects the trade ticket's "Sell" button to the sell use case. Call after
   * {@link #addTradeTicketView()}.
   *
   * @return this builder
   * @throws IllegalStateException if the trade ticket hasn't been added
   */
  public AppBuilder addSellUseCase() {
    if (tradeTicketView == null) {
      throw new IllegalStateException("Call addTradeTicketView() before addSellUseCase()");
    }
    SellPresenter presenter = new SellPresenter(sellViewModel);
    SellInteractor interactor = new SellInteractor(
        sellDataAccess, presenter, stockData, sessionHolder, new UuidIdGenerator(),
        Clock.systemUTC(), commissionPolicy);
    tradeTicketView.setSellController(new SellController(interactor));
    return this;
  }


  // ---- 07 Portfolio (US-07) ----

  /**
   * Adds the portfolio screen. Each time it's opened it loads the portfolio again, and
   * clicking a holding opens its Stock detail.
   */
  public AppBuilder addPortfolioView() {
    portfolioView = new PortfolioView(portfolioViewModel, navigation);
    portfolioView.setOpenStock(this::openStock);
    viewManagerModel.addPropertyChangeListener(event -> {
      if (ViewNames.PORTFOLIO.equals(viewManagerModel.getState())) {
        portfolioView.open();
      }
    });
    return addScreen(ViewNames.PORTFOLIO, SidebarItem.PORTFOLIO, portfolioView);
  }

  /**
   * Connects the Portfolio screen, and the Dashboard's total value, buying power and Stocks
   * list, to the view-portfolio use case. It reads the positions and ledger the buy and sell
   * use cases saved, and a price for each holding. Call after {@link #addPortfolioView()}, and
   * after {@link #addDashboardView()} for the Dashboard to show them.
   *
   * @return this builder
   * @throws IllegalStateException if the portfolio screen hasn't been added
   */
  public AppBuilder addPortfolioUseCase() {
    if (portfolioView == null) {
      throw new IllegalStateException("Call addPortfolioView() before addPortfolioUseCase()");
    }
    PortfolioPresenter presenter = new PortfolioPresenter(portfolioViewModel);
    PortfolioInteractor interactor = new PortfolioInteractor(
        portfolioDataAccess, presenter, getStockData(), sessionHolder,
        Clock.system(MARKET_ZONE));
    PortfolioController controller = new PortfolioController(interactor);
    portfolioView.setController(controller);
    if (dashboardView != null) {
      dashboardView.setPortfolioController(controller);
    }
    return this;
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
   * buy use case saved, from the same data. Call after {@link #addTradeHistoryView()}.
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
        new TradeHistoryInteractor(tradeHistoryDataAccess, presenter, sessionHolder);
    tradeHistoryView.setController(new TradeHistoryController(interactor, presenter));
    return this;
  }

  // ---- 10 Realized gains (US-12) ----

  /** Adds the realized gains report. Each time it's opened it loads the report again. */
  public AppBuilder addRealizedGainsView() {
    realizedGainsView = new RealizedGainsView(realizedGainsViewModel);
    viewManagerModel.addPropertyChangeListener(event -> {
      if (ViewNames.REALIZED_GAINS.equals(viewManagerModel.getState())) {
        realizedGainsView.open();
      }
    });
    return addScreen(ViewNames.REALIZED_GAINS, SidebarItem.REALIZED_GAINS, realizedGainsView);
  }

  /**
   * Connects the Realized gains screen to the realized gains use case. It reads the sales and
   * ledger entries the sell use case saved. Call after {@link #addRealizedGainsView()}.
   *
   * @return this builder
   * @throws IllegalStateException if the realized gains screen hasn't been added
   */
  public AppBuilder addRealizedGainsUseCase() {
    if (realizedGainsView == null) {
      throw new IllegalStateException(
          "Call addRealizedGainsView() before addRealizedGainsUseCase()");
    }
    RealizedGainsPresenter presenter = new RealizedGainsPresenter(realizedGainsViewModel);
    RealizedGainsInteractor interactor =
        new RealizedGainsInteractor(realizedGainsDataAccess, presenter, sessionHolder);
    realizedGainsView.setController(new RealizedGainsController(interactor));
    return this;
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
    frame.addWindowListener(new WindowAdapter() {
      @Override
      public void windowClosing(WindowEvent event) {
        close();
      }
    });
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

  /**
   * Closes the data stores, waiting for a save that is still running. Split out of
   * {@link #build()} so tests can run headless.
   */
  void close() {
    priceRefresh.stop();
    closeData.run();
  }

  JPanel getCardPanel() {
    return cardPanel;
  }

  ViewManagerModel getViewManagerModel() {
    return viewManagerModel;
  }

  CommissionPolicy getCommissionPolicy() {
    return commissionPolicy;
  }

  StockDataGateway getStockData() {
    if (cache == null) {
      return stockData;
    }
    return cache;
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
        new ShellView(viewName, selected, navigation, loggedInViewModel, this::logOut,
            this::openNewTradeTicket, content),
        viewName);
    return this;
  }
}
