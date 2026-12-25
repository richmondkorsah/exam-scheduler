# Build with Maven, ship a JRE. The build image carries a JDK and the whole
# dependency tree; keeping it out of the runtime image is most of the size.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Dependencies resolve from the POM alone, so this layer survives a source-only
# change and the usual rebuild does not re-download the internet.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src ./src
RUN mvn -q -B clean package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /build/target/*.jar app.jar

# Nothing is written to disk -- the timetable is read from the jar into memory
# -- so there is no volume to mount and no reason to run as root.
RUN useradd --system --create-home --uid 10001 app
USER app

# Shell form on purpose: PORT is injected at runtime, and exec form would pass
# the literal string "${PORT}" to the JVM.
CMD exec java -XX:MaxRAMPercentage=75 -jar app.jar --server.port=${PORT:-8080}
