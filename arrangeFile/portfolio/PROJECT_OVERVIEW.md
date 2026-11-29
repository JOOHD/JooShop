# JooShop — Spring Boot 쇼핑몰 백엔드

> Spring Boot 3 기반 쇼핑몰 백엔드 프로젝트.
> JWT 쿠키 인증 · OAuth2 소셜 로그인 · DDD Aggregate Root · Docker/EC2 CI-CD 배포 · Iamport 결제 연동을 직접 설계·구현했습니다.

🔗 [API 문서 (Postman)](https://documenter.getpostman.com/view/16649127/2sB2cUC3Qn) · API 문서 (Swagger): 서버 실행 후 `/swagger-ui/index.html`에서 확인 가능
🔗 라이브 데모 — AWS EC2 실제 배포 (비용 절감을 위해 필요할 때만 가동, 접속 주소는 요청 시 안내. 도메인/HTTPS는 포폴 목적상 의도적으로 생략)
🔗 [ERD](ERD.md) — 전체 테이블 구조 다이어그램

---

## 기술 스택

| 분류 | 기술 | 선택 이유 |
|---|---|---|
| Language | Java 17 | Record, sealed class 등 최신 문법 활용 |
| Framework | Spring Boot 3 / Spring Security 6 | 최신 Security 아키텍처 (SecurityFilterChain 분리) |
| ORM | Spring Data JPA + QueryDSL | 정적 쿼리는 파생쿼리, 동적 필터링은 QueryDSL로 분리 |
| Database | MySQL 8 | 트랜잭션 / FK / UNIQUE 제약 기반 무결성 관리 |
| Cache / 상태 | Redis | Access Token 블랙리스트, 최근 본 상품 / 조회수 ZSet |
| 인증 | JWT (HttpOnly Cookie) + OAuth2 | Stateless + XSS 방어 동시 달성 |
| 결제 | Iamport (포트원) REST | 클라이언트 위변조 방지 서버 검증 구조 |
| View | Thymeleaf | SSR 기반, JS/jQuery Fetch로 동적 처리 |
| 빌드 | Gradle | |

---

## 아키텍처 & 핵심 설계 결정

### 레이어드 아키텍처 — 단방향 의존

```
Controller  →  Service  →  Repository
                ↑
           도메인 메서드 (Entity)
```

- Controller는 요청/응답 파싱만. 비즈니스 로직 없음.
- Service가 타 도메인 정보를 필요로 할 때 **Repository 직접 참조 금지** — 반드시 해당 도메인 Service를 통해서만 접근.
- 예: `CartService`가 회원 정보 필요 시 `MemberRepository` 직접 참조 → `MemberAccountService.findMemberById()`로 변경.

### DDD Aggregate Root — Setter 없는 엔티티

`Member` / `Orders` / `Product`를 Aggregate Root로 지정.
외부에서 상태를 직접 변경할 수 없고 반드시 도메인 메서드를 통해서만 변경.

```java
// ❌ 안티패턴 — 의도가 없고, 검증도 없고, 어디서든 바꿀 수 있음
member.setStatus("BANNED");

// ✅ 도메인 메서드 — 의도가 드러나고, 내부 검증 포함
member.ban();
member.activate();
order.complete();
```

- `@NoArgsConstructor(access = PROTECTED)` — JPA 복원용 통로만 열고 외부 `new` 차단
- 생성은 정적 팩토리 메서드(`Member.registerGeneral()`, `Orders.createOrder()`)로만 허용
- DTO는 `static from(Entity)` 패턴으로 변환 책임 분리

### SecurityFilterChain 이중 분리

단일 체인으로 REST API와 브라우저 요청을 함께 처리하면 **에러 응답 형식(JSON vs 리다이렉트)**과 **세션 전략(Stateless vs 세션 유지)**이 충돌한다.

```
Order 1: apiSecurityFilterChain  →  /api/**
  STATELESS, CSRF 비활성, JWT 검증, JSON 401/403 응답

Order 2: webSecurityFilterChain  →  /**
  Form Login, OAuth2, CSRF 활성, 리다이렉트 응답
```

두 체인을 분리함으로써 REST 클라이언트와 브라우저 각각의 요구사항을 독립적으로 충족.

---

## 주요 기능 구현

### 1. 인증 — JWT + HttpOnly Cookie + Redis Blacklist

**왜 localStorage 대신 HttpOnly 쿠키인가?**

localStorage에 JWT를 저장하면 XSS 공격으로 토큰 탈취가 가능하다.
HttpOnly 쿠키는 JavaScript에서 접근이 불가하여 XSS로 토큰을 읽어갈 수 없다.

**왜 Access + Refresh 이중 토큰인가?**

Access Token만 쓰면 만료 시 로그인을 다시 해야 한다.
Refresh Token을 DB + Redis에 저장하여 Access 만료 시 재발급, **서버에서 Refresh 자체를 무효화(로그아웃/탈취 시 삭제)**할 수 있다.

**로그아웃 — Redis Blacklist**

JWT는 Stateless라 서버에서 토큰을 강제 무효화할 수 없는 게 약점이다.
로그아웃 시 **Access Token을 Redis에 블랙리스트로 등록 (남은 만료 시간 TTL)** 하여 해당 토큰이 다시 사용되면 403으로 차단.

```
로그아웃 요청 (POST /logout)
  → Access Token Redis 블랙리스트 등록 (TTL = 토큰 남은 시간)
  → Refresh Token DB 삭제
  → HttpOnly 쿠키 만료 처리
```

**TokenCookieWriter — 환경별 쿠키 정책 중앙화**

로그인 성공 핸들러(Form, OAuth2, 이메일 인증)마다 쿠키 코드가 중복되어 있었다.
`TokenCookieWriter` 하나로 집중하고 `app.secure` 값 하나로 로컬↔운영 쿠키 정책을 자동 분기.

```
HttpOnly + SameSite=Lax 고정, Secure는 app.secure로만 분기
로컬(HTTP): Secure=false / 운영(HTTPS): Secure=true
(화면과 API가 같은 출처라 SameSite=None이 필요 없고, API 체인은 CSRF 토큰 검사를 끄고 있어 Lax가 방어선이라 None을 제거함)
```

**로그인 방식**

```
POST /formLogin        → FormLoginSuccessHandler  → JWT 쿠키 발급
GET  /oauth2/{kakao|naver} → OAuth2LoginSuccessHandler → JWT 쿠키 발급
```

Form Login + OAuth2 통합 흐름 모두 `TokenService.issueLoginTokens()`로 토큰 발급 일원화.

---

### 2. 주문/결제 — 설계 단순화: Redis 2단계 → Cart→DB 직접 저장

**초기 설계 — Redis 임시 저장 후 DB 반영**

처음엔 "결제 도중 이탈하거나 결제가 실패했을 때 DB에 미완료 주문이 남으면 데이터 정합성이 깨진다"는 문제의식으로, 장바구니를 고르면 우선 Redis에 임시 주문을 저장(`order:{memberId}`)해두고, 결제가 실제로 성공했을 때만 DB에 영구 저장하는 2단계 구조로 설계했다.

```
[Before]
장바구니 선택 → Redis 임시 주문 저장
  → Iamport 결제 요청 → imp_uid 서버 전달
  → 서버 금액 재검증 통과 → Redis 데이터를 Orders/OrderProduct로 변환해 DB 저장
  → 결제 실패/이탈 시 → Redis TTL 만료로 자동 소멸 (DB엔 흔적 안 남음)
```

**리팩토링 — 왜 걷어냈나**

프로젝트를 다시 들여다보면서, Redis 임시 저장이 막으려던 문제(미완료 주문이 DB에 남는 것)는 애초에 **"결제가 성공했을 때만 주문을 생성한다"**는 순서만 지키면 Redis 없이도 똑같이 해결된다는 걸 확인했다. Redis 2단계 구조는 흔한 쇼핑몰 클론 코딩 예제에서 그대로 가져온 패턴이었고, 이 프로젝트 규모에서는 Redis 의존성·TTL 관리·직렬화 비용만 늘리는 불필요한 복잡도였다.

```
[After]
장바구니 선택(cartIds) → 배송/결제 정보와 함께 confirmOrder() 한 번 호출
  → Cart 조회 → Orders 생성 → OrderProduct 연결 → DB 저장
  (전부 하나의 @Transactional(rollbackFor = Exception.class) 안에서 처리)
```

`OrderService.confirmOrder()` 하나로 통합해, 중간에 예외가 나도 부분 데이터가 DB에 남지 않도록 트랜잭션으로 원자성을 보장했다. Redis는 주문 관리에서 완전히 손을 떼고, 지금은 "최근 본 상품" 조회 이력 관리에만 쓰인다 — **"일단 넣고 보는" Redis 활용이 아니라, 각 기술을 실제로 필요한 곳에만 쓰도록 역할을 재정리**한 경험.

**서버가 금액의 기준이다 (이후 재설계)**

처음엔 "클라이언트가 보낸 금액 vs Iamport 실결제액"만 비교했는데, 결제 검증 코드를 점검하면서, 비교 대상이 둘 다 클라이언트를 거치는 값이라 서버가 믿을 기준이 없다는 점을 확인하고 서버 계산 금액 기준으로 구조를 다시 잡았다.

- **주문 생성 시 서버가 확정**: 할인가(`Product.getDiscountedPrice`)와 배송비(`Orders.calculateDeliveryFee`)를 서버가 계산해 PENDING 주문과 주문번호(merchantUid)를 발급. 화면은 서버 미리보기 API(`/api/v1/order/preview`) 값만 보여 준다.
- **결제 후 검증**: `imp_uid`로 Iamport를 직접 조회해 실결제액을 가져오고, 주문 행 잠금 → 소유자 → 주문번호 → 멱등성 → 상태(PENDING) → **DB 금액 == PG 금액** 순으로 확인. 불일치·결제 불가 상태면 승인된 결제를 자동 취소.
- **중복 결제 방어**: 조회 → 주문 행 잠금(`SELECT ... FOR UPDATE`) → `PaymentRecord.imp_uid` UNIQUE. 예상 문제를 미리 예방한 구현이며, 동시 요청 5개 비교 테스트에서 조회만 쓰면 5건 → 3겹 적용 시 1건.
- **상태 전이 / 정리**: `PaymentStatus.canTransitionTo`로 허용된 전이만 통과. 30분 넘게 결제 안 된 PENDING 주문은 만료 배치가 취소하고 재고 복구. 주문내역의 "주문 취소"도 PG 환불 후 재고를 되돌린다.
- **바로 구매와 장바구니**는 같은 주문 로직(`OrderLine`)으로 처리하고, 타인 장바구니 접근(IDOR)은 소유자 검증으로 차단.
- 자세한 설계와 겪은 문제 24건: [`PAYMENT_DESIGN.md`](../concepts/PAYMENT_DESIGN.md), 장애 기록 #9, #11, #12는 [`TROUBLESHOOTING.md`](../concepts/TROUBLESHOOTING.md).
- **한계**: 웹훅과 PG 결제 상태(`paid`) 재확인은 설계만 했고, 실결제 완료·취소 구간은 테스트 결제창 제약으로 자동 테스트까지만 검증했다.

---

### 3. 상품 — QueryDSL 동적 필터링 + Redis 조회수 랭킹

**QueryDSL 동적 필터링**

조건(할인/추천/카테고리)과 정렬(최신/가격 오름차순·내림차순)을 조합한 동적 쿼리를 JPQL 문자열이 아닌 타입 안전한 QueryDSL `BooleanBuilder`로 조립.
파라미터가 없으면 조건을 추가하지 않는 방식으로 `null` 조건 누락 버그를 원천 차단.

**Redis ZSet 실시간 조회수 랭킹**

```java
// 상품 조회 시 score 누적
redisTemplate.opsForZSet().incrementScore("product_views", productId, 1);

// 상위 N개 ID 조회 후 DB에서 상품 정보 조회
redisTemplate.opsForZSet().reverseRange("product_views", 0, limit - 1);
```

ZSet을 선택한 이유: score(조회수) 기준 정렬이 내장되어 별도 정렬 쿼리 없이 랭킹 조회 가능.

---

### 4. 인가 — @RequiresRole AOP

Spring Security 기본 `@PreAuthorize`는 Controller 레벨에서만 역할 검증이 된다.
**Service 메서드 단위** 역할 검증이 필요해 커스텀 `@RequiresRole` 어노테이션을 AOP로 직접 구현.

```java
@RequiresRole({MemberRole.ADMIN, MemberRole.SELLER})
public Long createProduct(ProductRequestDto dto, Long memberId) { ... }
```

Controller가 아닌 Service에서 검증하므로 API 경로가 변경되어도 인가 로직은 Service에 고정.

---

### 5. 예외 처리 — GlobalExceptionHandler 일원화

각 Controller에 흩어져 있던 `try-catch` 블록을 `@RestControllerAdvice`로 일원화.
커스텀 예외 + 표준 응답 DTO(status / message / code)로 에러 응답 형식 통일.

```
인증 예외 → 401
도메인 예외 (회원 없음, 재고 없음) → 404 / 400 + 메시지
검증 예외 (@Valid 실패) → 400 + 필드별 메시지
결제 예외 → 500 + 메시지
```

Controller는 정상 흐름만 작성. 예외 처리는 GlobalExceptionHandler에서만.

---

## 트러블슈팅

### 1. JPA `save()` 했는데 DB에 없다 — flush 시점 오해

**증상**: `save()` 로그는 출력됐는데 DB에 데이터가 없음. 상품 목록 페이지 빈 화면.

**원인 분석**: `save()`가 DB에 즉시 INSERT하는 게 아니라는 점을 놓쳤다.

```
save(product)          → 영속성 컨텍스트 등록 (DB INSERT 아직 아님)
save(productManagement) → flush 시점에 INSERT 실행
                          → category_id = null (NOT NULL 제약 위반)
                          → 예외 발생 → 트랜잭션 전체 롤백
```

"저장 로그는 있는데 DB엔 없다" = **트랜잭션 롤백**이 원인이었다.

**해결**: 필수 연관 엔티티(Category, Color)를 사전에 DB에 확보한 뒤 참조.
코드 레벨에서 null 여부를 미리 체크하여 flush 시점 이전에 차단.

**러닝포인트**: `save()`는 "영속성 컨텍스트 등록"이지 "DB INSERT"가 아니다. 실제 DB 반영은 flush/commit 시점. 제약 위반은 그때 터진다.

---

### 2. `save()` 안 불렀는데 UPDATE 쿼리가 나간다 — Dirty Checking + 스키마 충돌

**증상**: 소셜 로그인 활성화 흐름에서 `save()` 호출 없이 UNIQUE 제약 충돌 발생.

**원인 분석 — 두 가지가 겹쳤다**

① **Dirty Checking**: `findBySocialId()`로 조회한 영속 엔티티에서 `activate()`만 호출했을 뿐인데, 트랜잭션 종료 시 JPA가 변경을 감지하여 자동 UPDATE를 생성.

```java
Member member = memberRepository.findBySocialId(socialId).get(); // 영속 상태
member.activate(); // save() 없음 → commit 시 JPA가 자동 UPDATE 생성
```

② **중복 UNIQUE 인덱스**: 개발 환경 `ddl-auto` 자동 생성 과정에서 `social_id` 컬럼에 동일 기준 인덱스가 중복 생성되어 있었다. 자동 UPDATE가 이 중복 인덱스와 충돌.

**해결**: 중복 인덱스 제거 + `social_id` 빈 문자열을 null로 정규화하여 UNIQUE 기준 일원화.

**러닝포인트**: JPA에서 영속 엔티티는 `save()` 없이도 commit 시 변경이 DB에 반영된다. "UNIQUE 충돌"을 디버깅할 때는 **"왜 UPDATE가 발생했나"** 와 **"왜 충돌하는 데이터가 있나"** 를 분리해서 보아야 한다.

---

### 3. DB에는 있는데 객체에는 없다 — 양방향 연관관계 일관성

**증상**: 썸네일 데이터가 DB에 정상 저장됐는데 상품 조회 시 썸네일 리스트가 비어있음.

**원인 분석**: FK(연관관계 주인)만 설정하고 부모 엔티티의 컬렉션에 추가하지 않았다.

```java
// ❌ DB FK는 연결됐지만 Product 객체의 리스트엔 추가 안 됨
new ProductThumbnail(product, imageUrl);

// product.getProductThumbnails() → 빈 리스트 반환
```

JPA는 DB가 아닌 **영속성 컨텍스트(객체 그래프)** 기준으로 동작하기 때문에, DB에 FK가 연결되어 있어도 객체 그래프에 추가되지 않으면 조회 시 비어있다.

**해결**: 연관관계 편의 메서드로 객체와 DB 상태를 동시에 관리.

```java
public void addThumbnail(ProductThumbnail thumbnail) {
    this.productThumbnails.add(thumbnail); // 객체 그래프 연결
    thumbnail.setProduct(this);            // FK 설정
}
```

**러닝포인트**: 양방향 연관관계에서 한쪽만 설정하면 DB와 객체 상태가 불일치한다. 편의 메서드로 항상 양쪽을 동시에 관리.

---

### 4. 순환 참조 — SecurityConfig Bean 초기화 순서 문제

**증상**: 애플리케이션 기동 시 `BeanCurrentlyInCreationException` 발생.

**원인 분석**: `SecurityConfig`에서 `JWTFilterV3` 생성 시 `MemberService`를 필드 주입으로 받으려 했는데, Spring Bean 초기화 순서상 순환 참조가 발생.

```
SecurityConfig (초기화 중)
  → JWTFilterV3 생성 → MemberService 필요
  → MemberService (초기화 중) → SecurityConfig 참조
  → 순환 참조 → 기동 실패
```

**① `@Lazy` 시도 → 실패**: 지연 초기화로 우회했지만 Filter 초기화 시점 문제가 해결되지 않았고 디버깅이 더 복잡해졌다.

**② 최종 해결 — 메서드 파라미터로 전달**

```java
// SecurityConfig에서 Bean을 필드로 주입받지 않고 메서드 파라미터로 전달
JWTFilterV3 jwtFilter = new JWTFilterV3(jwtUtil, redisTemplate, memberService);
```

Bean 초기화 시점의 순환 참조 자체를 회피.

**러닝포인트**: `@Lazy`는 순환 참조를 "지연"시킬 뿐이지 해결이 아니다. 더 중요한 것은 **SecurityConfig가 MemberService를 직접 참조하는 것 자체가 계층 침범**이었다는 점 — 이 트러블슈팅을 계기로 FilterFactory 패턴으로 분리했다.

---

## 리팩토링 이력 — 설계 개선 과정

이 프로젝트는 초기 구현 후 구조적인 문제를 발견하고 리팩토링한 이력이 있다.

### Form Login 단일화 — JSON API 로그인 제거

**이전**: `/api/login` JSON 엔드포인트(LoginFilter)와 Form Login이 공존.
**문제 의식**: 브라우저 기반 쇼핑몰에서 JSON API 로그인은 불필요한 복잡도. Spring Security 표준 흐름을 우회하는 커스텀 필터를 유지하는 비용이 크다.
**결과**: `LoginFilter`, `CustomJsonEmailPasswordAuthenticationFilter`, `MemberAuthService` 삭제. Form Login 단일화로 Spring Security 표준 흐름 활용.

### 인증 계층 분리 — JWT 계층이 Member 도메인을 직접 건드리지 않도록

**이전**: `JWTFilter`, `LoginFilter`에 토큰 생성·저장 로직이 섞여 있었고, `SecurityContext`에 `Member` 엔티티를 직접 저장.
**문제**: 인증 인프라 코드가 Member 도메인을 오염시킴. 필터가 너무 많은 책임.
**결과**:
- `TokenService`로 JWT 발급/재발급 비즈니스 로직 집중
- `JWTUtil`은 생성/파싱/검증 순수 유틸로만 제한
- `SecurityContext`에는 `Member` 엔티티 대신 `CustomUserDetails`(Snapshot DTO) 저장
- 인증 계층과 도메인 계층 경계 확립

### CustomLogoutFilter — Spring 내장 LogoutFilter 버그 해결

**이전**: Spring Security 내장 LogoutFilter 사용.
**문제**: Spring 기본 `LogoutFilter`(order ~900)가 `CustomLogoutFilter`(order ~1299)보다 먼저 실행되어, Redis 블랙리스트 등록과 쿠키 초기화가 되기 전에 로그아웃 처리가 완료됐다.
**결과**: 내장 LogoutFilter를 비활성화하고 `CustomLogoutFilter`가 `POST /logout`을 단독 처리하도록 변경. 필터 실행 순서 문제 해결.

### RestTemplate → WebClient 전환 (KakaoOAuthClient)

**이전**: `new RestTemplate()`으로 매번 생성 (커넥션 풀 없음) + Spring 6 deprecated.
**결과**: `WebClient` Bean으로 등록하여 재사용, `.onStatus()`로 4xx/5xx 에러 선언적 처리.

```java
return webClient.post()
    .uri(KAKAO_TOKEN_URI)
    .retrieve()
    .onStatus(HttpStatusCode::is4xxClientError, response ->
        response.bodyToMono(String.class)
            .map(body -> new IllegalStateException("카카오 토큰 요청 실패: " + body))
    )
    .bodyToMono(OAuthTokenResponse.class)
    .block();
```

### Dummy(더미) 시드 데이터 → Demo(데모) 시드 데이터로 명칭·구조 정리

**이전**: 초기 데이터를 채우는 클래스/필드/컬럼이 전부 "Dummy"로 명명되어 있었다 (`DummyProductInitializer`, `Product.dummy`, 카테고리도 전부 "DUMMY" 하나로 묶임).
**문제 의식**: "Dummy"는 원래 테스트 코드에서 쓰고 버리는 데이터를 뜻하는데, 이 클래스는 실제로 운영(EC2)에서도 상시 실행되어 라이브 데모 화면을 채우는 역할을 한다 — 이름이 실제 역할과 맞지 않았다. 또한 카테고리를 하나로 퉁쳐놓은 탓에 카테고리별 필터링/홈 화면 "카테고리별 쇼핑" 같은 기능을 아예 만들 수 없는 구조적 한계가 있었다.
**결과**:
- `DummyProductInitializer`/`DummyProductViewsInitializer` → `DemoProductInitializer`/`DemoProductViewsInitializer`로 리네임 (패키지도 `global/dummy` → `global/demo`)
- `Product.dummy` 필드 → `Product.demo`, `createDummy()` → `createDemo()`, `findDummyIds()` → `findDemoIds()`
- 상품 10개를 "저지 / 상의 / 액세서리" 3개의 실제 카테고리로 분류 (기존엔 전부 단일 카테고리) → 카테고리 필터링 API(QueryDSL)가 실제로 의미 있게 동작
- CommandLineRunner로 초기 데이터를 채우는 패턴 자체는 유지 (Spring 진영에서도 흔히 쓰는 방식) — 문제는 패턴이 아니라 그 안의 데이터 구조가 지나치게 단순했던 것이라 판단, 클래스를 걷어내는 대신 데이터 품질을 올리는 방향으로 리팩토링

---

## 개선 방향 (Self-review)

| 항목 | 현재 | 개선 방향 |
|---|---|---|
| 배포 | Docker + EC2, GitHub Actions로 push 시 자동 빌드/배포 | RDS(관리형 DB) + S3 이미지 스토리지로 확장 |
| 배포 안정성 | 이미지 태그 누적으로 디스크 100% 차 배포가 조용히 실패했던 경험 → `docker image prune -af`로 재발 방지 | 디스크/컨테이너 상태 모니터링 알림 추가 |
| 이미지 저장 | 외부 URL 참조 | S3 직접 업로드 + presigned URL |
| 테스트 | Service 레이어 단위 테스트(Order/Payment/MemberAccount/WishList) + 통합 테스트(주문 확정 롤백, 재고 동시성, N+1 쿼리 수), JUnit5 + Mockito + H2, 전체 통과. Jacoco 핵심 서비스 라인 커버리지: order.service 85% / members.service 65% / payment.service 61% / wishList.service 100% — 프로젝트 전체 평균(약 13%)은 테스트가 없는 Controller/Security/Admin 계층까지 포함된 수치라 별도로 표기 | Controller 계층(MockMvc) 테스트 추가, 결제 취소·환불 흐름 통합 테스트 |
| 모니터링 | 없음 | Spring Actuator + 로그 집계 |
| HTTPS | 없음 (포트폴리오 목적상 도메인 연결은 의도적으로 보류) | Nginx + Let's Encrypt SSL |
| 결제 검증 | Iamport 서버 검증 | 웹훅 기반 이중 검증 추가 |

---

## Redis 활용 전략 요약

| 용도 | 키 패턴 | TTL | 자료구조 |
|---|---|---|---|
| Access Token 블랙리스트 | `blacklist:{accessToken}` | 토큰 남은 만료 시간 | String |
| 최근 본 상품 | (회원별 조회 이력) | - | ZSet |
| 조회수 랭킹 | `product_views` | 영구 | ZSet |
| 프로필 이미지 캐시 | `profileImages::{memberId}` | 60분 | String |

> Refresh Token은 Redis가 아니라 JPA DB(`RefreshTokenRepository`)에 저장 — 위 표는 Redis 키만 정리한 것.

---

## 인증 흐름 요약

```
[Form Login]
POST /formLogin → UsernamePasswordAuthFilter → CustomUserDetailsService
→ BCrypt 검증 → FormLoginSuccessHandler → TokenService → TokenCookieWriter → 쿠키 발급

[OAuth2]
GET /oauth2/{provider} → CustomOAuth2UserService → OAuth2MemberService (findOrCreate)
→ OAuth2LoginSuccessHandler → TokenService → TokenCookieWriter → 쿠키 발급

[매 요청]
JWTFilterV3 → Redis blacklist 확인 → JWTUtil 검증 → SecurityContext 세팅

[재발급]
POST /api/v1/reissue → TokenService.reissue() → 기존 삭제 → 새 토큰 발급

[로그아웃]
POST /logout → CustomLogoutFilter → Redis 블랙리스트 등록 + DB 삭제 + 쿠키 만료
```
