# Paper Trading App

[![CI](https://github.com/EfrenMedina/team-project/actions/workflows/ci.yml/badge.svg)](https://github.com/EfrenMedina/team-project/actions/workflows/ci.yml)

Practise investing in real stocks with $100,000 of pretend money. No risk, real prices, every
dollar accounted for.

A Java 17 desktop app (Swing with FlatLaf, SQLite, Maven) built with Clean Architecture for CSC207,
Fall 2026, by Efren Medina Arias, Ian Shi, Andrei Mazin and Abdulhadi Alnowailaty.

![Portfolio screen: four holdings with their prices, today's change and profit or loss, and the account's total value and cash](docs/screenshots/07-portfolio.png)

## Run the app

You need JDK 17 and Maven 3.9 or newer.

```bash
git clone https://github.com/EfrenMedina/team-project.git
```

```bash
cd team-project
```

### With live prices (real data)

1. Get two free API keys: [Finnhub](https://finnhub.io/register) and
   [Twelve Data](https://twelvedata.com/pricing).
2. Copy the example config. `config.properties` is git-ignored, so your keys are never committed.

   ```bash
   cp config.example.properties config.properties
   ```

3. Edit `config.properties`:

   ```properties
   data.mode=real
   finnhub.api.key=YOUR_FINNHUB_KEY
   twelvedata.api.key=YOUR_TWELVE_DATA_KEY
   ```

4. Start the app, then click **Sign up**:

   ```bash
   mvn compile exec:java
   ```

Your account, trades and watchlist are saved in `data/papertrade.db`, so they are still there next
time. Delete that file to start over. Without both keys, real mode falls back to recorded prices
and says so when it starts.

### Without keys (recorded data)

```bash
mvn compile exec:java
```

This is the default (`data.mode=fake`): recorded prices for AAPL, MSFT, GOOGL, AMZN and NVDA, and
accounts kept in memory until the app closes. The window title says "(fake data)".

In IntelliJ, run `app.Main` instead. `-Ddata.mode=real` or `-Ddata.mode=fake` on the command line
overrides the file, and the `FINNHUB_API_KEY` and `TWELVEDATA_API_KEY` environment variables
override its keys.

## User stories

| | User story | Owner |
|---|---|---|
| US-01 | As a new user, I want to sign up with a username and password so that I can start practising with $100,000 of pretend money. | Efren |
| US-02 | As a returning user, I want to log in and out so that I come back to my own account and money. | Efren |
| US-03 | As an investor, I want to search for a company by its name or ticker so that I can find the stock I am looking for. | Ian |
| US-04 | As an investor, I want to see a stock's current price, a price chart and key facts so that I can decide whether to buy it. | Andrei |
| US-05 | As a trader, I want to buy shares at today's price so that I can build a portfolio without ever buying twice by clicking twice. | Efren |
| US-06 | As a trader, I want to sell shares I own so that I get the cash back. | Abdulhadi |
| US-07 | As a trader, I want to see what I own and whether each holding is up or down so that I know how my investments are doing. | Abdulhadi |
| US-08 | As a trader, I want to see every buy and sell I have made so that I can look back on my decisions. | Abdulhadi |
| US-09 | As an investor, I want to keep a watchlist of stocks I don't own yet so that I can follow their prices before buying. | Ian |
| US-12 | As a trader, I want to see how much I actually made or lost on the shares I sold so that I know my real results. | Abdulhadi |
| US-15 | As a trader, I want to see real, current market prices, with a backup source if one is down, so that practising feels like the real market. | Andrei |

Each owner also built shared pieces: Efren the SQLite database, the money ledger and CI; Ian the
core entities, the app shell, the price cache and commission; Andrei the API spike, fake data mode
and the architecture tests; Abdulhadi the shared UI kit. Work was planned as tickets on our Jira
board (project `SCRUM`).

| Dashboard | Buy | Stock detail |
|---|---|---|
| ![Dashboard](docs/screenshots/02-dashboard.png) | ![Order filled](docs/screenshots/05-buy.png) | ![Stock detail](docs/screenshots/04-stock-detail.png) |

## How it works

**Clean Architecture.** Four layers, and dependencies only point inward:

| Layer | Package | Contains |
|---|---|---|
| Entities | `entity/` | `User`, `Account`, `Order`, `Trade`, `Money`, `JournalEntry`, the ledger |
| Use cases | `usecase/` | Interactors, input and output boundaries, data access interfaces, `StockDataGateway` |
| Interface adapters | `interfaceadapter/` | Controllers, presenters, states, view models |
| Frameworks and drivers | `view/`, `dataaccess/`, `app/` | Swing screens, SQLite DAOs, the API clients, `AppBuilder` |

[`ArchitectureTest`](src/test/java/architecture/ArchitectureTest.java) fails the build if a rule
breaks: `entity` uses only Java; `usecase` uses only `entity` and Java; neither touches Swing, SQL,
HTTP, JSON or files; and `view` never uses `dataaccess`.

**Market data.** Use cases ask the `StockDataGateway` interface, so they never know where prices
come from. `RealStockDataGateway` uses [Finnhub](https://finnhub.io/docs/api) for quotes, search
and company profiles, and [Twelve Data](https://twelvedata.com/docs) for daily price history and as
a backup when Finnhub fails. `InMemoryStockDataGateway` wraps it and keeps quotes for 60 seconds
and history for a day, to stay within the free plans (60 and 8 requests a minute).
`FakeStockDataGateway` serves recorded data. More in [`docs/stock-data.md`](docs/stock-data.md).

**Money.** Amounts are integer cents. Cash is never stored as a number: every movement is a
balanced journal entry, and balances are worked out from the ledger
([`docs/ledger.md`](docs/ledger.md)). Every buy and sell pays a flat commission, $4.95 unless
`commission.fee` in `config.properties` says otherwise (0 for none). Realized gains are shown after
fees: the sale's commission and the buy commissions of the shares sold.

**Persistence.** In real mode everything is saved in SQLite: users, accounts, orders, trades,
positions, journal entries and watchlists. A trade's order, trade, position and journal entry are
saved in one transaction, so either all of them are saved or none is. The tables are in
[`schema.sql`](src/main/resources/schema.sql).

## Accessibility

Every screen works without a mouse, all text is at least 13 pt with at least 4.5:1 contrast, and
gains and losses always have a + or − sign as well as a colour.
[`AccessibilityTest`](src/test/java/app/AccessibilityTest.java) checks text sizes, contrast and
control names on every screen.

| Keys | What they do |
|---|---|
| Tab, Shift+Tab | Move between controls; a screen opens on its own first control |
| Enter | Log in, sign up, search, buy or sell, apply filters, open the selected holding |
| Arrow keys | Switch Buy and Sell, change the chart range, move between table rows |
| Delete, or Shift+F10 for the menu | Remove the selected watchlist stock |
| Ctrl+1 to Ctrl+5 (⌘ on a Mac) | Dashboard, Search, Portfolio, History, Realized gains |
| Ctrl+T (⌘T on a Mac) | A new, empty trade ticket |

| Screen | No mouse needed | Tab order | Enter submits | Controls named | 13 pt or more | Not colour alone |
|---|---|---|---|---|---|---|
| Login and sign up | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Dashboard | ✅ | ✅ | — | ✅ | ✅ | ✅ |
| Search | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Stock detail | ✅ | ✅ | — | ✅ | ✅ | ✅ |
| Trade ticket | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Portfolio | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Trade history | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Realized gains | ✅ | ✅ | — | ✅ | ✅ | ✅ |

— means the screen has no form to submit.

## Development

```bash
mvn clean verify
```

This runs every test, the architecture rules, Checkstyle (Google style, no warnings) and JaCoCo,
which fails the build if any line of the entities or use cases isn't covered. CI runs the same
command on every pull request. Reports: `target/site/jacoco/index.html` and
`target/checkstyle-result.xml`.

- **Workflow:** every change is a Jira ticket and a pull request into `main` with one approval and a
  passing build. Branches start with the ticket key, e.g. `SCRUM-33-buy-shares`.
- **Use case pattern:** `InputBoundary`, `InputData`, `Interactor`, `OutputBoundary`, `OutputData`
  and `DataAccessInterface` in `usecase/<name>/`; `Controller`, `Presenter`, `State` and
  `ViewModel` in `interfaceadapter/<name>/`. `app/AppBuilder` wires each screen and use case.
- **Tests:** an in-memory DAO, a fake presenter and a fixed `Clock`, as in
  [`ExampleInteractorTest`](src/test/java/app/ExampleInteractorTest.java). Names follow
  `action_condition_result`. Never call the real APIs in tests; use `FakeStockDataGateway`.
- **Money** is integer cents, never `double`.

More: [`docs/wireframes/`](docs/wireframes/) (every screen),
[`docs/ui-guide.md`](docs/ui-guide.md) (theme and accessibility rules),
[`docs/stock-data.md`](docs/stock-data.md), [`docs/ledger.md`](docs/ledger.md) and
[`TeamContract.md`](TeamContract.md).
