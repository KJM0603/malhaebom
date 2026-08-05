FROM eclipse-temurin:17-jdk AS base
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew
# 의존성 캐시 레이어
RUN ./gradlew dependencies --no-daemon || true
COPY src ./src

FROM base AS test
RUN ./gradlew test --no-daemon

FROM test AS build
RUN ./gradlew clean bootJar -x test --no-daemon

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
