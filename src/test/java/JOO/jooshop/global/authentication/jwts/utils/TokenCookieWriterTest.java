package JOO.jooshop.global.authentication.jwts.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 인증 쿠키 속성 테스트.
 * - 항상 HttpOnly, SameSite=Lax (None 금지: /api/** 체인은 CSRF 토큰 검사를 끄고 있어 Lax가 방어선)
 * - Secure는 app.secure(HTTPS 여부)에 따라서만 달라진다
 */
class TokenCookieWriterTest {

    private TokenCookieWriter writerWith(boolean secure) {
        TokenCookieWriter writer = new TokenCookieWriter();
        ReflectionTestUtils.setField(writer, "secureCookie", secure);
        return writer;
    }

    @Test
    @DisplayName("로컬(HTTP): HttpOnly + SameSite=Lax, Secure 없음")
    void localCookie() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        writerWith(false).write(response, "access-jwt", "refresh-jwt");

        List<String> cookies = response.getHeaders("Set-Cookie");
        assertThat(cookies).hasSize(2);
        assertThat(cookies).allSatisfy(c -> {
            assertThat(c).contains("HttpOnly");
            assertThat(c).contains("SameSite=Lax");
            assertThat(c).doesNotContain("Secure");
        });
    }

    @Test
    @DisplayName("운영(HTTPS): HttpOnly + Secure + SameSite=Lax, None 아님")
    void secureCookie() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        writerWith(true).write(response, "access-jwt", "refresh-jwt");

        List<String> cookies = response.getHeaders("Set-Cookie");
        assertThat(cookies).hasSize(2);
        assertThat(cookies).allSatisfy(c -> {
            assertThat(c).contains("HttpOnly");
            assertThat(c).contains("Secure");
            assertThat(c).contains("SameSite=Lax");
            assertThat(c).doesNotContain("SameSite=None");
        });
    }

    @Test
    @DisplayName("로그아웃: 삭제 쿠키도 생성과 같은 속성(Max-Age=0)으로 내려간다")
    void clearCookie() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        writerWith(true).clear(response);

        List<String> cookies = response.getHeaders("Set-Cookie");
        assertThat(cookies).hasSize(2);
        assertThat(cookies).allSatisfy(c -> {
            assertThat(c).contains("Max-Age=0");
            assertThat(c).contains("SameSite=Lax");
            assertThat(c).contains("Secure");
        });
    }
}
