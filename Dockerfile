# Stage 1: build the jar with the Maven wrapper (tests run in the CI workflow, not here)
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q -DskipTests package && cp target/*.jar /app.jar

# Stage 2: runtime image, run as a non-root user
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S -g 10001 estafette && adduser -S -u 10001 -G estafette -H -h /app estafette \
    && mkdir -p /app/config /app/data && chown -R estafette:estafette /app
WORKDIR /app
# The jar stays owned by root (read-only for the app); config/ and data/ are writable
COPY --from=build /app.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
