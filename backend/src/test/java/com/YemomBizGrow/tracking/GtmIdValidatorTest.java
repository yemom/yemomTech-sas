package com.YemomBizGrow.tracking;

import com.YemomBizGrow.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GtmIdValidatorTest {

    @Test
    void acceptsValidGtmContainerIdsAndNormalizesCase() {
        assertThat(GtmIdValidator.normalizeAndValidateContainerId("gtm-abc1234"))
                .isEqualTo("GTM-ABC1234");
        assertThat(GtmIdValidator.normalizeAndValidateContainerId("  GTM-WXYZ99  "))
                .isEqualTo("GTM-WXYZ99");
    }

    @Test
    void rejectsMalformedOrInjectionContainerIds() {
        assertThatThrownBy(() -> GtmIdValidator.normalizeAndValidateContainerId(null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> GtmIdValidator.normalizeAndValidateContainerId("GTM-123"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> GtmIdValidator.normalizeAndValidateContainerId("GTM-12345678901"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> GtmIdValidator.normalizeAndValidateContainerId("GTM-ABC';alert(1)//"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> GtmIdValidator.normalizeAndValidateContainerId("UA-123456-1"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void validatesEnvironmentIdAndAuthToken() {
        assertThat(GtmIdValidator.validateEnvironmentId(null)).isNull();
        assertThat(GtmIdValidator.validateEnvironmentId("  env-2 ")).isEqualTo("env-2");
        assertThatThrownBy(() -> GtmIdValidator.validateEnvironmentId("env-abc"))
                .isInstanceOf(BadRequestException.class);

        assertThat(GtmIdValidator.validateAuthToken("abcDEF12_34-56")).isEqualTo("abcDEF12_34-56");
        assertThatThrownBy(() -> GtmIdValidator.validateAuthToken("<script>"))
                .isInstanceOf(BadRequestException.class);
    }
}
