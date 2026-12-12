package JOO.jooshop.admin.orders.controller;

import JOO.jooshop.admin.common.AdminPageResponse;
import JOO.jooshop.admin.orders.model.AdminOrderDetailResponse;
import JOO.jooshop.admin.orders.model.AdminOrderListResponse;
import JOO.jooshop.admin.orders.model.AdminOrderSearchCondition;
import JOO.jooshop.admin.orders.service.AdminOrderExcelService;
import JOO.jooshop.admin.orders.service.AdminOrderService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@Tag(name = "관리자 - 주문", description = "관리자 전용 주문 조회/상태 변경")
@RestController
@RequestMapping("/api/v1/admin/orders")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminOrderApiController {

    // 한 번에 가져올 수 있는 최대 건수 (너무 큰 값으로 서버에 부담을 주는 요청 방지)
    private static final int MAX_PAGE_SIZE = 100;

    private final AdminOrderService adminOrderService;
    private final AdminOrderExcelService adminOrderExcelService;

    /**
     * 관리자 주문 목록 조회
     * - status: PENDING / COMPLETE / CANCELED (없으면 전체)
     * - keyword: 주문자명 또는 상품명에 포함된 글자
     * - from, to: 주문일 범위 (yyyy-MM-dd, 두 날짜 모두 포함)
     * - page: 0부터 시작, size: 기본 20건
     */
    @GetMapping
    public ResponseEntity<AdminPageResponse<AdminOrderListResponse>> getOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AdminOrderSearchCondition condition = AdminOrderSearchCondition.of(status, keyword, from, to);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));

        return ResponseEntity.ok(adminOrderService.getOrders(condition, pageable));
    }

    /**
     * 관리자 주문 엑셀 다운로드 (목록과 같은 조건, 페이징 없이 최대 50,000건)
     */
    @GetMapping("/export")
    public void exportExcel(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response
    ) throws IOException {
        AdminOrderSearchCondition condition = AdminOrderSearchCondition.of(status, keyword, from, to);

        String filename = "orders_" + LocalDate.now() + ".xlsx";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString());

        adminOrderExcelService.write(condition, response.getOutputStream());
    }

    /**
     * 관리자 주문 상세 조회
     */
    @GetMapping("/{orderId}")
    public ResponseEntity<AdminOrderDetailResponse> getOrderDetail(@PathVariable Long orderId) {
        return ResponseEntity.ok(adminOrderService.getOrderDetail(orderId));
    }
}
