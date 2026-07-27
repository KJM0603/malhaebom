FROM eclipse-temurin:17-jdk

WORKDIR /app

COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle

RUN chmod +x gradlew

ENV GRADLE_USER_HOME=/root/.gradle

EXPOSE 8080

CMD ["sh", "./gradlew", "bootRun", "--no-daemon"]
