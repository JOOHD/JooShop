package JOO.jooshop.admin.orders.model;

import JOO.jooshop.order.entity.Orders;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminOrderListResponse {

    /**
     * 주문번호
     * 주문자명
     * 전화번호
     * 총액
     * 상태
     * 주문일
     * 상품 요약
     */

    private Long orderId;
    private String ordererName;
    private String phoneNumber;
    private BigDecimal totalPrice;      // 상품 합계 (배송비 제외)
    private BigDecimal deliveryFee;     // 배송비
    private BigDecimal payAmount;       // 결제 금액 = 상품 합계 + 배송비 (화면의 "총 결제금액")
    private String status;
    private LocalDateTime orderDate;
    private String productSummary;

    /**
     * Orders 엔티티 → 관리자 주문 목록 응답 DTO
     */
    public static AdminOrderListResponse from(Orders order) {
        return AdminOrderListResponse.builder()
                .orderId(order.getOrderId())
                .ordererName(order.getOrdererName())
                .phoneNumber(order.getPhoneNumber())
                .totalPrice(order.getTotalPrice())
                .deliveryFee(order.getDeliveryFee())
                .payAmount(order.getPayAmount())
                .status(order.getPaymentStatus().name())
                .orderDate(order.getOrderDay())
                .productSummary(order.getProductNameSummary())
                .build();
    }
}