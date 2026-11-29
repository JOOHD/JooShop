package JOO.jooshop.global.authentication.jwts.utils;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * JWT를 HttpOnly Cookie에 저장하거나 요청 쿠키에서 읽고,
 * 로그아웃 시 만료 쿠키로 삭제한다.
 *
 * 어떤 쿠키를 언제 내려줄지(Secure 여부 분기)는 TokenCookieWriter가 담당한다.
 * CookieUtil은 쿠키 생성/조회/삭제의 저수준 구현에 집중한다.
 */
public final class CookieUtil {

    private CookieUtil() {}

    /**
     * 인증 쿠키 생성: HttpOnly, SameSite=Lax 고정. Secure 여부만 환경(HTTPS 여부)에 따라 달라진다.
     *
     * SameSite=None을 쓰지 않는 이유:
     * 화면(Thymeleaf)과 API가 같은 출처라 크로스 사이트 쿠키 전송이 필요 없고,
     * /api/** 체인은 CSRF 토큰 검사를 끄고 있어 "다른 사이트에서 온 요청에는 쿠키를 붙이지 않는" Lax가
     * 사실상 CSRF 방어선이기 때문이다. None이면 이 방어선이 사라진다.
     */
    public static void addAuthCookie(
            HttpServletResponse response,
            String name,
            String value,
            int maxAgeSeconds,
            boolean secure
    ) {
        addCookie(response, name, value, maxAgeSeconds, secure, "Lax");
    }

    /**
     * 인증 쿠키 삭제 (Max-Age=0). 삭제도 생성과 같은 속성으로 내려야 브라우저가 같은 쿠키로 인식한다.
     */
    public static void deleteAuthCookie(HttpServletResponse response, String name, boolean secure) {
        addCookie(response, name, "", 0, secure, "Lax");
    }

    /**
     * 요청 쿠키에서 특정 이름의 쿠키 값을 조회한다.
     */
    public static String getCookieValue(HttpServletRequest request, String cookieName) {
        if (request.getCookies() == null) {
            return null;
        }

        for (Cookie cookie : request.getCookies()) {
            if (cookieName.equals(cookie.getName())) {
                return URLDecoder.decode(cookie.getValue(), StandardCharsets.UTF_8);
            }
        }

        return null;
    }

    /**
     * Set-Cookie 헤더를 직접 생성한다.
     * Servlet Cookie 객체는 SameSite 속성을 지원하지 않아 헤더 방식을 사용한다.
     */
    private static void addCookie(
            HttpServletResponse response,
            String name,
            String value,
            int maxAgeSeconds,
            boolean secure,
            String sameSite
    ) {
        String encodedValue = URLEncoder.encode(value, StandardCharsets.UTF_8);

        StringBuilder cookieBuilder = new StringBuilder()
                .append(name).append("=").append(encodedValue)
                .append("; Max-Age=").append(maxAgeSeconds)
                .append("; Path=/")
                .append("; HttpOnly")
                .append("; SameSite=").append(sameSite);

        if (secure) {
            cookieBuilder.append("; Secure");
        }

        response.addHeader("Set-Cookie", cookieBuilder.toString());
    }
}