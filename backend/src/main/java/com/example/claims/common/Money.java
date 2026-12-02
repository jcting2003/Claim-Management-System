package com.example.claims.common;

import java.math.BigDecimal;
import java.util.Currency;

public final class Money {
  private Money() {}

  public static BigDecimal positive(String value, String currency) {
    try {
      BigDecimal amount = new BigDecimal(value);
      if (amount.signum() <= 0
          || amount.precision() - amount.scale() > 17
          || amount.stripTrailingZeros().scale()
              > Currency.getInstance(currency).getDefaultFractionDigits())
        throw ApiException.invalid(
            "Amount must be positive and use the policy currency precision.");
      return amount.setScale(2);
    } catch (NumberFormatException | NullPointerException | ArithmeticException e) {
      throw ApiException.invalid("Enter a valid monetary amount.");
    }
  }
}
