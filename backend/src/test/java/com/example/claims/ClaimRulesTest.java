package com.example.claims;

import com.example.claims.claims.ClaimRules;
import com.example.claims.common.ApiException;
import com.example.claims.common.Money;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.*;

class ClaimRulesTest {
    @Test void lifecycleRequiresReviewAndInformationResponse() {
        assertThat(ClaimRules.next("SUBMITTED", "start-review")).isEqualTo("UNDER_REVIEW");
        assertThat(ClaimRules.next("UNDER_REVIEW", "request-information")).isEqualTo("INFORMATION_NEEDED");
        assertThatThrownBy(() -> ClaimRules.next("INFORMATION_NEEDED", "approve")).isInstanceOf(ApiException.class);
        assertThat(ClaimRules.next("INFORMATION_NEEDED", "respond")).isEqualTo("UNDER_REVIEW");
        assertThat(ClaimRules.next("UNDER_REVIEW", "approve")).isEqualTo("APPROVED");
        assertThatThrownBy(() -> ClaimRules.next("SETTLED", "reject")).isInstanceOf(ApiException.class);
    }
    @Test void moneyRespectsCurrencyAndPositivePayout() {
        assertThat(Money.positive("38000.00", "THB")).isEqualByComparingTo(new BigDecimal("38000"));
        assertThatThrownBy(() -> Money.positive("1.01", "KRW")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Money.positive("0", "THB")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Money.positive("-1", "THB")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Money.positive("NaN", "THB")).isInstanceOf(ApiException.class);
    }
}
