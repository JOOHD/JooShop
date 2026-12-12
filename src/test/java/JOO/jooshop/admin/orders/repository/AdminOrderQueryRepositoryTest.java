package JOO.jooshop.admin.orders.repository;

import JOO.jooshop.admin.orders.model.AdminOrderSearchCondition;
import JOO.jooshop.global.queries.QueryDSLConfig;
import JOO.jooshop.members.entity.Member;
import JOO.jooshop.order.entity.Orders;
import JOO.jooshop.order.entity.enums.PayMethod;
import JOO.jooshop.payment.entity.PaymentStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 관리자 주문 조회 쿼리(QueryDSL) 검증.
 * 주문 4건(김철수 대기 / 이영희 완료 / 김민수 완료 / 박지민 취소)을 저장해 두고
 * 상태·검색어·기간 조건과 페이징이 DB 쿼리에서 맞게 동작하는지 확인한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase
@Import({QueryDSLConfig.class, AdminOrderQueryRepository.class})
class AdminOrderQueryRepositoryTest {

    @Autowired AdminOrderQueryRepository queryRepository;
    @Autowired AdminOrderRepository orderRepository;
    @PersistenceContext EntityManager em;

    private Member member;

    @BeforeEach
    void setUp() {
        member = Member.registerGeneral(
                "admin-query@example.com", "encodedPw", "홍길동", "길동이", "010-1234-5678", "uuid-admin-query");
        em.persist(member);

        saveOrder("김철수", "order_1", PaymentStatus.PENDING);
        saveOrder("이영희", "order_2", PaymentStatus.COMPLETE);
        saveOrder("김민수", "order_3", PaymentStatus.COMPLETE);
        saveOrder("박지민", "order_4", PaymentStatus.CANCELED);
        em.flush();
        em.clear();
    }

    @Test
    @DisplayName("조건이 없으면 전체 주문이 최신순(나중에 만든 주문이 먼저)으로 나온다")
    void noCondition_returnsAllNewestFirst() {
        Page<Orders> page = queryRepository.search(cond(null, null, null, null), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent().get(0).getOrdererName()).isEqualTo("박지민");
    }

    @Test
    @DisplayName("상태 조건: 결제 완료(COMPLETE)만 조회된다")
    void statusFilter() {
        Page<Orders> page = queryRepository.search(cond("COMPLETE", null, null, null), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).allMatch(o -> o.getPaymentStatus() == PaymentStatus.COMPLETE);
    }

    @Test
    @DisplayName("검색어 조건: 주문자명에 '김'이 포함된 주문만 조회된다")
    void keywordFilter() {
        Page<Orders> page = queryRepository.search(cond(null, "김", null, null), PageRequest.of(0, 20));

        assertThat(page.getContent())
                .extracting(Orders::getOrdererName)
                .containsExactlyInAnyOrder("김철수", "김민수");
    }

    @Test
    @DisplayName("상태와 검색어를 함께 주면 둘 다 만족하는 주문만 조회된다")
    void statusAndKeyword() {
        Page<Orders> page = queryRepository.search(cond("COMPLETE", "김", null, null), PageRequest.of(0, 20));

        assertThat(page.getContent())
                .extracting(Orders::getOrdererName)
                .containsExactly("김민수");
    }

    @Test
    @DisplayName("기간 조건: 오늘~오늘이면 오늘 만든 주문이 모두 나온다 (종료일 포함)")
    void dateRange_includesToday() {
        LocalDate today = LocalDate.now();

        Page<Orders> page = queryRepository.search(cond(null, null, today, today), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(4);
    }

    @Test
    @DisplayName("기간 조건: 시작일이 내일이거나 종료일이 어제면 아무것도 나오지 않는다")
    void dateRange_outside() {
        LocalDate today = LocalDate.now();

        Page<Orders> afterToday = queryRepository.search(
                cond(null, null, today.plusDays(1), null), PageRequest.of(0, 20));
        Page<Orders> beforeToday = queryRepository.search(
                cond(null, null, null, today.minusDays(1)), PageRequest.of(0, 20));

        assertThat(afterToday.getTotalElements()).isZero();
        assertThat(beforeToday.getTotalElements()).isZero();
    }

    @Test
    @DisplayName("페이징: 3건씩 나누면 1페이지 3건, 2페이지 1건이고 전체 건수·페이지 수가 맞다")
    void paging() {
        Page<Orders> first = queryRepository.search(cond(null, null, null, null), PageRequest.of(0, 3));
        Page<Orders> second = queryRepository.search(cond(null, null, null, null), PageRequest.of(1, 3));

        assertThat(first.getContent()).hasSize(3);
        assertThat(second.getContent()).hasSize(1);
        assertThat(first.getTotalElements()).isEqualTo(4);
        assertThat(first.getTotalPages()).isEqualTo(2);
    }

    // ---------- helper ----------

    private AdminOrderSearchCondition cond(String status, String keyword, LocalDate from, LocalDate to) {
        return AdminOrderSearchCondition.of(status, keyword, from, to);
    }

    // 주문 1건 저장. 목표 상태가 COMPLETE/CANCELED면 허용된 전이(markPaid/markCanceled)로 바꾼다.
    private void saveOrder(String ordererName, String merchantUid, PaymentStatus target) {
        Orders order = Orders.createOrder(member, ordererName, "010-1234-5678", "12345",
                "서울시 강남구", null, PayMethod.card, merchantUid);
        if (target == PaymentStatus.COMPLETE) order.markPaid();
        if (target == PaymentStatus.CANCELED) order.markCanceled();
        orderRepository.save(order);
    }
}
