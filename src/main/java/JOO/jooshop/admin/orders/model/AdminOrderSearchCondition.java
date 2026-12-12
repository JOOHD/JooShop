package JOO.jooshop.admin.orders.model;

import JOO.jooshop.payment.entity.PaymentStatus;

import java.time.LocalDate;

/**
 * 관리자 주문 조회 조건.
 * 값이 null(또는 빈 문자열)인 항목은 조건에서 제외된다.
 * 목록 조회, 엑셀 다운로드, 통계가 같은 조건을 쓰도록 한 곳에 모았다.
 */
public record AdminOrderSearchCondition(
        PaymentStatus status,   // null이면 전체 상태
        String keyword,         // 주문자명 또는 상품명에 포함된 글자
        LocalDate from,         // 주문일 시작 (이 날짜 포함)
        LocalDate to            // 주문일 끝 (이 날짜 포함)
) {

    // 화면에서 받은 문자열을 검증해서 조건 객체로 만든다. 잘못된 값은 IllegalArgumentException(→ 400).
    public static AdminOrderSearchCondition of(String status, String keyword, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("시작일이 종료일보다 늦을 수 없습니다.");
        }
        return new AdminOrderSearchCondition(parseStatus(status), keyword, from, to);
    }

    private static PaymentStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return PaymentStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("지원하지 않는 주문 상태입니다. (" + status + ")");
        }
    }
}
