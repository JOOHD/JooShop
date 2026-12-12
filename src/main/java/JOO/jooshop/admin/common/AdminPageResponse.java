package JOO.jooshop.admin.common;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * 관리자 목록 API의 페이징 응답.
 * Spring Data의 Page 객체를 그대로 JSON으로 내보내면 구조가 버전에 따라 달라질 수 있어서,
 * 화면이 쓰는 값만 골라 고정된 형태로 내려준다.
 *
 * page는 0부터 시작한다.
 */
public record AdminPageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {

    public static <T> AdminPageResponse<T> from(Page<T> page) {
        return new AdminPageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
