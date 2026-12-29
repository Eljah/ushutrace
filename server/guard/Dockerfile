FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml ./
COPY src/ src/
RUN mvn -B -ntp verify

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/target/lib/ lib/
COPY --from=build /build/target/ushu-guard-1.0.0.jar guard.jar
USER 65532:65532
ENTRYPOINT ["java","-XX:MaxRAMPercentage=50","-cp","guard.jar:lib/*","ru.eljah.ushu.guard.BudgetGuard"]
