package app;

import entity.FlatFeeCommission;
import entity.Money;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Start-up settings for the app.
 *
 * <p>{@code data.mode} picks the data sources {@link AppBuilder} wires in:
 *
 * <ul>
 *   <li>{@code fake} (default): recorded stock data and in-memory DAOs. Needs no API keys and
 *       keeps nothing between runs.
 *   <li>{@code real}: live stock data from Finnhub and Twelve Data, and the SQLite DAOs, which keep
 *       users and trades in {@code data/papertrade.db}. Without both API keys, stock data comes
 *       from the recorded data instead and the app says so when it starts.
 * </ul>
 *
 * <p>Set it in {@code config.properties} ({@code data.mode=real}) or on the command line ({@code
 * -Ddata.mode=real}). The command line wins.
 *
 * <p>The API keys come from the {@code FINNHUB_API_KEY} and {@code TWELVEDATA_API_KEY}
 * environment variables, or else from {@code finnhub.api.key} and {@code twelvedata.api.key} in
 * {@code config.properties}. {@link #toString()} never shows them.
 *
 * <p>{@code commission.fee} in {@code config.properties} is the flat fee charged on every buy
 * and sell, for example {@code 4.95}; {@code 0} means no fee. If it isn't set, or there is no
 * {@code config.properties}, the fee is {@link FlatFeeCommission#DEFAULT_FEE} ($4.95).
 *
 * @param dataMode which data sources to use
 * @param finnhubKey the Finnhub API key; empty if not set
 * @param twelveDataKey the Twelve Data API key; empty if not set
 * @param commissionFee the fee per trade; zero means free trades
 */
public record AppConfig(
    DataMode dataMode, String finnhubKey, String twelveDataKey, Money commissionFee) {

  /** The data mode's key, in both {@code config.properties} and system properties. */
  public static final String DATA_MODE_KEY = "data.mode";

  /** The Finnhub key's name in {@code config.properties}. */
  public static final String FINNHUB_KEY = "finnhub.api.key";

  /** The Twelve Data key's name in {@code config.properties}. */
  public static final String TWELVE_DATA_KEY = "twelvedata.api.key";

  /** The commission fee's name in {@code config.properties}. */
  public static final String COMMISSION_FEE_KEY = "commission.fee";

  /** The environment variable that overrides {@link #FINNHUB_KEY}. */
  public static final String FINNHUB_ENV = "FINNHUB_API_KEY";

  /** The environment variable that overrides {@link #TWELVE_DATA_KEY}. */
  public static final String TWELVE_DATA_ENV = "TWELVEDATA_API_KEY";

  private static final Path CONFIG_FILE = Path.of("config.properties");

  /** Which data sources the app uses. */
  public enum DataMode {
    FAKE,
    REAL
  }

  /**
   * Creates the settings, trimming the keys.
   *
   * @throws NullPointerException if any argument is null
   * @throws IllegalArgumentException if {@code commissionFee} is negative
   */
  public AppConfig {
    Objects.requireNonNull(dataMode, "dataMode");
    finnhubKey = Objects.requireNonNull(finnhubKey, "finnhubKey").trim();
    twelveDataKey = Objects.requireNonNull(twelveDataKey, "twelveDataKey").trim();
    Objects.requireNonNull(commissionFee, "commissionFee");
    if (commissionFee.isNegative()) {
      throw new IllegalArgumentException("Commission fee can't be negative: " + commissionFee);
    }
  }

  /**
   * Creates settings with the default commission fee, {@link FlatFeeCommission#DEFAULT_FEE}.
   *
   * @param dataMode which data sources to use
   * @param finnhubKey the Finnhub API key; empty if not set
   * @param twelveDataKey the Twelve Data API key; empty if not set
   */
  public AppConfig(DataMode dataMode, String finnhubKey, String twelveDataKey) {
    this(dataMode, finnhubKey, twelveDataKey, FlatFeeCommission.DEFAULT_FEE);
  }

  /**
   * Creates settings with no API keys, for fake data and tests.
   *
   * @param dataMode which data sources to use
   */
  public AppConfig(DataMode dataMode) {
    this(dataMode, "", "");
  }

  /**
   * Returns whether both API keys are set.
   *
   * @return true if neither key is empty
   */
  public boolean hasApiKeys() {
    return !finnhubKey.isEmpty() && !twelveDataKey.isEmpty();
  }

  /** Shows the data mode and whether each key is set, never the keys themselves. */
  @Override
  public String toString() {
    return "AppConfig[dataMode=" + dataMode
        + ", finnhubKey=" + (finnhubKey.isEmpty() ? "not set" : "set")
        + ", twelveDataKey=" + (twelveDataKey.isEmpty() ? "not set" : "set")
        + ", commissionFee=" + commissionFee + "]";
  }

  /**
   * Reads {@code config.properties} from the working directory, if present, then applies any
   * {@code -Ddata.mode} override and the API key environment variables.
   *
   * @return the settings to start the app with
   */
  public static AppConfig load() {
    Properties file = new Properties();
    if (Files.exists(CONFIG_FILE)) {
      try (InputStream in = Files.newInputStream(CONFIG_FILE)) {
        file.load(in);
      } catch (IOException e) {
        throw new UncheckedIOException("Could not read " + CONFIG_FILE.toAbsolutePath(), e);
      }
    }
    return from(file, System.getProperty(DATA_MODE_KEY), System.getenv());
  }

  /**
   * Builds settings from the config file's properties and the overrides.
   *
   * @param file properties read from {@code config.properties} (may be empty)
   * @param override the {@code -Ddata.mode} value, or null if not given
   * @param env the environment variables
   * @return the settings
   * @throws IllegalArgumentException if the mode is not {@code fake} or {@code real}, or the
   *     commission fee is not an amount of zero or more
   */
  static AppConfig from(Properties file, String override, Map<String, String> env) {
    String value = override != null ? override : file.getProperty(DATA_MODE_KEY, "fake");
    DataMode mode;
    try {
      mode = DataMode.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          DATA_MODE_KEY + " must be 'fake' or 'real', but was '" + value + "'", e);
    }
    String finnhub = key(env, FINNHUB_ENV, file, FINNHUB_KEY);
    String twelveData = key(env, TWELVE_DATA_ENV, file, TWELVE_DATA_KEY);
    return new AppConfig(mode, finnhub, twelveData, commissionFee(file));
  }

  /** Returns the file's commission fee, or the default fee if it is missing or blank. */
  private static Money commissionFee(Properties file) {
    String value = file.getProperty(COMMISSION_FEE_KEY, "").trim();
    if (value.isEmpty()) {
      return FlatFeeCommission.DEFAULT_FEE;
    }
    Money fee;
    try {
      fee = Money.of(value);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(feeError(value), e);
    }
    if (fee.isNegative()) {
      throw new IllegalArgumentException(feeError(value));
    }
    return fee;
  }

  /** The message for a commission fee that isn't an amount of zero or more. */
  private static String feeError(String value) {
    return COMMISSION_FEE_KEY + " must be an amount of zero or more, such as 4.95 or 0, but was '"
        + value + "'";
  }

  /** Returns the environment variable if it is set and not blank, else the file's value. */
  private static String key(
      Map<String, String> env, String variable, Properties file, String property) {
    String fromEnv = env.get(variable);
    if (fromEnv != null && !fromEnv.isBlank()) {
      return fromEnv;
    }
    return file.getProperty(property, "");
  }
}
