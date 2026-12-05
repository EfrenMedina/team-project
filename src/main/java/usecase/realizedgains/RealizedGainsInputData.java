package usecase.realizedgains;

/**
 * Which sales the realized gains report covers.
 *
 * @param year the calendar year (UTC) of the sales to show, or null for all time
 */
public record RealizedGainsInputData(Integer year) {

  /** Every sale ever made. */
  public static final RealizedGainsInputData ALL_TIME = new RealizedGainsInputData(null);
}
