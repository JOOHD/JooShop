package JOO.jooshop.admin.orders.service;

import JOO.jooshop.admin.orders.model.AdminOrderSearchCondition;
import JOO.jooshop.admin.orders.repository.AdminOrderQueryRepository;
import JOO.jooshop.order.entity.Orders;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 관리자 주문 엑셀(.xlsx) 생성.
 * - 화면과 같은 검색 조건(AdminOrderQueryRepository.buildWhere)을 쓴다.
 * - SXSSFWorkbook: 메모리에는 일정 행만 두고 나머지는 임시 파일로 흘려보내 큰 데이터에도 메모리를 아낀다.
 * - 엑셀 수식 주입 방지: 주문자명·상품명이 =, +, -, @ 로 시작하면 앞에 ' 를 붙여 수식으로 실행되지 않게 한다.
 */
@Service
@RequiredArgsConstructor
public class AdminOrderExcelService {

    // 한 번에 내려받을 수 있는 최대 건수
    public static final int MAX_EXPORT_ROWS = 50_000;

    private static final String[] HEADERS = {
            "주문번호", "주문일시", "주문자명", "전화번호", "상품", "상태", "상품 합계", "배송비", "결제 금액"
    };
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AdminOrderQueryRepository queryRepository;

    @Transactional(readOnly = true)
    public void write(AdminOrderSearchCondition cond, OutputStream out) throws IOException {
        List<Orders> orders = queryRepository.findForExport(cond, MAX_EXPORT_ROWS);

        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            Sheet sheet = workbook.createSheet("주문 목록");

            CellStyle headerStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);

            CellStyle moneyStyle = workbook.createCellStyle();
            moneyStyle.setDataFormat(workbook.createDataFormat().getFormat("#,##0"));

            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowNum = 1;
            for (Orders o : orders) {
                Row row = sheet.createRow(rowNum++);
                row.createCell(0).setCellValue(o.getOrderId());
                row.createCell(1).setCellValue(o.getOrderDay() == null ? "" : o.getOrderDay().format(DATE_TIME));
                row.createCell(2).setCellValue(safe(o.getOrdererName()));
                row.createCell(3).setCellValue(safe(o.getPhoneNumber()));
                row.createCell(4).setCellValue(safe(o.getProductNameSummary()));
                row.createCell(5).setCellValue(statusLabel(o));
                money(row, 6, o.getTotalPrice() == null ? 0 : o.getTotalPrice().doubleValue(), moneyStyle);
                money(row, 7, o.getDeliveryFee() == null ? 0 : o.getDeliveryFee().doubleValue(), moneyStyle);
                money(row, 8, o.getPayAmount().doubleValue(), moneyStyle);
            }

            // 열 너비는 고정값 (자동 맞춤은 SXSSF에서 느리다)
            int[] widths = {10, 20, 14, 16, 36, 12, 14, 12, 14};
            for (int i = 0; i < widths.length; i++) {
                sheet.setColumnWidth(i, widths[i] * 256);
            }

            workbook.write(out);
            workbook.dispose(); // 임시 파일 삭제
        }
    }

    private void money(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private String statusLabel(Orders o) {
        return switch (o.getPaymentStatus()) {
            case PENDING -> "결제 대기";
            case COMPLETE -> "결제 완료";
            case CANCELED -> "주문 취소";
        };
    }

    // null 방지 + 엑셀 수식 주입 방지
    static String safe(String value) {
        if (value == null) return "";
        if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) {
            return "'" + value;
        }
        return value;
    }
}
