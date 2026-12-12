package JOO.jooshop.admin.orders.repository;

import JOO.jooshop.admin.orders.model.AdminOrderSearchCondition;
import JOO.jooshop.order.entity.Orders;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.List;

import static JOO.jooshop.order.entity.QOrders.orders;

/**
 * 관리자 주문 조회용 동적 쿼리 (QueryDSL).
 *
 * 기존: findAll()로 전체 주문을 읽은 뒤 Java stream으로 거름 → 주문이 쌓일수록 느려지고 페이징·기간 조건이 없었다.
 * 개선: 상태·검색어·기간 조건과 정렬·페이징을 모두 DB 쿼리로 처리한다.
 */
@Repository
@RequiredArgsConstructor
public class AdminOrderQueryRepository {

    private final JPAQueryFactory queryFactory;

    // 조건에 맞는 주문을 최신순으로 한 페이지만 조회한다.
    public Page<Orders> search(AdminOrderSearchCondition cond, Pageable pageable) {
        BooleanBuilder where = buildWhere(cond);

        List<Orders> content = queryFactory.selectFrom(orders)
                .where(where)
                // 주문일이 같을 때도 순서가 고정되도록 orderId를 함께 정렬 기준으로 둔다 (페이지가 넘어갈 때 중복·누락 방지)
                .orderBy(orders.orderDay.desc(), orders.orderId.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        // 전체 건수 쿼리는 필요할 때만 실행된다 (첫 페이지가 다 안 차면 content 크기로 계산)
        JPAQuery<Long> countQuery = queryFactory.select(orders.count())
                .from(orders)
                .where(where);

        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    // 엑셀용: 같은 조건으로 페이징 없이 최신순 조회하되, 서버 보호를 위해 최대 limit건까지만 가져온다.
    public List<Orders> findForExport(AdminOrderSearchCondition cond, int limit) {
        return queryFactory.selectFrom(orders)
                .where(buildWhere(cond))
                .orderBy(orders.orderDay.desc(), orders.orderId.desc())
                .limit(limit)
                .fetch();
    }

    // 조건 → WHERE. 엑셀·통계에서도 같은 조건을 쓸 수 있게 공개한다.
    public BooleanBuilder buildWhere(AdminOrderSearchCondition cond) {
        BooleanBuilder builder = new BooleanBuilder();

        if (cond.status() != null) {
            builder.and(orders.paymentStatus.eq(cond.status()));
        }
        if (StringUtils.hasText(cond.keyword())) {
            String keyword = cond.keyword().trim();
            // 주문자명 또는 상품명에 포함. contains는 %, _ 같은 특수문자를 자동으로 이스케이프한다.
            builder.and(orders.ordererName.containsIgnoreCase(keyword)
                    .or(orders.productNameSummary.containsIgnoreCase(keyword)));
        }
        if (cond.from() != null) {
            builder.and(orders.orderDay.goe(cond.from().atStartOfDay()));
        }
        if (cond.to() != null) {
            // 종료일은 "그날 끝까지" 포함해야 하므로 다음 날 0시 미만으로 비교한다.
            builder.and(orders.orderDay.lt(cond.to().plusDays(1).atStartOfDay()));
        }
        return builder;
    }
}
