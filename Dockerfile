# 빌드 스테이지
FROM eclipse-temurin:17-jdk as builder
WORKDIR /workspace/app
COPY . .
RUN ./gradlew build

# 실행 스테이지 — 실행만 하면 되므로 jre로 충분 (jdk 대비 이미지 용량 절감)
FROM eclipse-temurin:17-jre
WORKDIR /app
# 시간대 통일: 컨테이너 기본값(UTC)이면 @CreationTimestamp가 UTC로 저장되어 한국 날짜 기준 조회/통계가 9시간 어긋난다
ENV TZ=Asia/Seoul
COPY --from=builder /workspace/app/build/libs/*.jar /app/app.jar
CMD ["java", "-Duser.timezone=Asia/Seoul", "-jar", "app.jar"]

