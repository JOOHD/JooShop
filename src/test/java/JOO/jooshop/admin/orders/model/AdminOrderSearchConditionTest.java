package JOO.jooshop.admin.orders.model;

import JOO.jooshop.payment.entity.PaymentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 관리자 주문 조회 조건 검증 — 화면이 보낸 문자열이 잘못됐을 때 400으로 이어지는 IllegalArgumentException이 나는지 확인한다.
 */
class AdminOrderSearchConditionTest {

    @Test
    @DisplayName("값이 모두 비어 있으면 조건 없음(전체 조회)이다")
    void emptyValues_meansNoCondition() {
        AdminOrderSearchCondition cond = AdminOrderSearchCondition.of("", null, null, null);

        assertThat(cond.status()).isNull();
        assertThat(cond.keyword()).isNull();
        assertThat(cond.from()).isNull();
        assertThat(cond.to()).isNull();
    }

    @Test
    @DisplayName("상태 문자열은 대소문자와 앞뒤 공백을 무시하고 PaymentStatus로 변환된다")
    void status_isParsed() {
        AdminOrderSearchCondition cond = AdminOrderSearchCondition.of(" complete ", null, null, null);

        assertThat(cond.status()).isEqualTo(PaymentStatus.COMPLETE);
    }

    @Test
    @DisplayName("지원하지 않는 상태 값(예전 화면의 PAID 등)은 거부한다")
    void unknownStatus_isRejected() {
        assertThatThrownBy(() -> AdminOrderSearchCondition.of("PAID", null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PAID");
    }

    @Test
    @DisplayName("시작일이 종료일보다 늦으면 거부한다")
    void fromAfterTo_isRejected() {
        assertThatThrownBy(() -> AdminOrderSearchCondition.of(
                null, null, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("시작일과 종료일이 같은 날이면 허용한다 (그날 하루 조회)")
    void sameDay_isAllowed() {
        LocalDate day = LocalDate.of(2026, 12, 10);

        AdminOrderSearchCondition cond = AdminOrderSearchCondition.of(null, null, day, day);

        assertThat(cond.from()).isEqualTo(day);
        assertThat(cond.to()).isEqualTo(day);
    }
}
