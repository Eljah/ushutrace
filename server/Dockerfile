FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml ./
COPY src/ src/
RUN mvn -B -ntp verify

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/target/lib/ lib/
COPY --from=build /build/target/ushu-progress-1.0.0.jar progress.jar
USER 65532:65532
ENTRYPOINT ["java","-XX:MaxRAMPercentage=55","-cp","progress.jar:lib/*","ru.eljah.ushu.server.Main"]
