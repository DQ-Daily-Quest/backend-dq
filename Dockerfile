# 1단계: 빌드 (Gradle 래퍼 + JDK 17). jar 는 아키텍처 중립이라 빌드 머신 네이티브 플랫폼에서 한 번만 컴파일한다.
FROM --platform=$BUILDPLATFORM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null 2>&1 || true
COPY src ./src
RUN ./gradlew --no-daemon bootJar -x test

# 2단계: 실행 (JRE 만, 비루트 사용자). 타깃 플랫폼(amd64/arm64)별로 만들어진다.
FROM eclipse-temurin:17-jre
RUN useradd --system --create-home --uid 1001 app
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -Duser.timezone=UTC"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
