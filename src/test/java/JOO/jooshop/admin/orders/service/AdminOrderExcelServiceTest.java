package JOO.jooshop.admin.orders.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AdminOrderExcelServiceTest {

    @Test
    @DisplayName("수식으로 시작하는 문자열은 앞에 ' 를 붙여 수식 주입을 막는다")
    void safe_blocksFormulaInjection() {
        assertThat(AdminOrderExcelService.safe("=SUM(A1:A9)")).isEqualTo("'=SUM(A1:A9)");
        assertThat(AdminOrderExcelService.safe("+1")).isEqualTo("'+1");
        assertThat(AdminOrderExcelService.safe("-1")).isEqualTo("'-1");
        assertThat(AdminOrderExcelService.safe("@cmd")).isEqualTo("'@cmd");
    }

    @Test
    @DisplayName("일반 문자열과 null은 그대로/빈 문자열로 처리한다")
    void safe_keepsNormalText() {
        assertThat(AdminOrderExcelService.safe("김철수")).isEqualTo("김철수");
        assertThat(AdminOrderExcelService.safe(null)).isEmpty();
        assertThat(AdminOrderExcelService.safe("")).isEmpty();
    }
}
