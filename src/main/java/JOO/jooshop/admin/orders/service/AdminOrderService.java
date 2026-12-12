package JOO.jooshop.admin.orders.service;

import JOO.jooshop.admin.common.AdminPageResponse;
import JOO.jooshop.admin.orders.model.AdminOrderDetailResponse;
import JOO.jooshop.admin.orders.model.AdminOrderListResponse;
import JOO.jooshop.admin.orders.model.AdminOrderSearchCondition;
import JOO.jooshop.admin.orders.repository.AdminOrderQueryRepository;
import JOO.jooshop.admin.orders.repository.AdminOrderRepository;
import JOO.jooshop.order.entity.Orders;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderService {

    private final AdminOrderRepository adminOrderRepository;
    private final AdminOrderQueryRepository adminOrderQueryRepository;

    /**
     * 관리자용 주문 목록 조회 (상태·검색어·기간 조건 + 페이징)
     * - 조건 처리와 페이징은 DB 쿼리에서 한다. (기존: 전체 조회 후 메모리에서 필터링)
     */
    public AdminPageResponse<AdminOrderListResponse> getOrders(AdminOrderSearchCondition cond, Pageable pageable) {
        return AdminPageResponse.from(
                adminOrderQueryRepository.search(cond, pageable).map(AdminOrderListResponse::from)
        );
    }

    /**
     * 관리자용 주문 상세 조회
     */
    public AdminOrderDetailResponse getOrderDetail(Long orderId) {
        Orders order = adminOrderRepository.findWithOrderProductsByOrderId(orderId)
                .orElseThrow(() -> new IllegalArgumentException("주문 정보를 찾을 수 없습니다. orderId=" + orderId));

        return AdminOrderDetailResponse.from(order);
    }
}
