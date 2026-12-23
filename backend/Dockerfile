FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -q package -DskipTests

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 999 app # on a Linux server, data/files must belong to this number
RUN mkdir /data && chown app /data
USER app
COPY --from=build /build/target/meeting-backend-*.jar /app.jar
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app.jar"]
