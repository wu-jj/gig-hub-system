package com.scxd.gig.purchase.command;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** 核对采购明细的请求校验、服务层复核和旧版整件数量兼容性。 */
class PurchaseItemCommandTest {
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "2.0", "2.000", "10.000", "999999999"})
    @DisplayName("正整数可提交，未填单位按件处理，未填用途留空")
    void acceptsWholeUnits(String number) {
        var item = new PurchaseItemCommand("轴承", "6301", new BigDecimal(number), "  ", null);
        assertThat(VALIDATOR.validate(item)).isEmpty();
        assertThat(item.validQuantity()).isTrue();
        assertThat(item.unit()).isEqualTo("件");
        assertThat(item.purpose()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.001", "2.500", "1000000000"})
    @DisplayName("非正数、小数及超出上限的数量均不得提交，不能自动取整")
    void rejectsInvalidQuantities(String number) {
        var item = new PurchaseItemCommand("轴承", "6301", new BigDecimal(number), "套", "更换");
        assertThat(VALIDATOR.validate(item)).isNotEmpty();
        assertThat(item.validQuantity()).isFalse();
        assertThat(item.quantity()).isEqualByComparingTo(number);
    }

    @Test
    @DisplayName("未填名称、规格或数量仍逐项拦截")
    void missingRequiredFields() {
        var item = new PurchaseItemCommand(" ", null, null, null, null);
        assertThat(VALIDATOR.validate(item)).extracting(error -> error.getPropertyPath().toString())
                .containsExactlyInAnyOrder("name", "specification", "quantity");
        assertThat(item.validQuantity()).isFalse();
    }
}
