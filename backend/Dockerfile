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

# Railway mounts a volume here so the database outlives a deploy. It is created
# so the app still starts when no volume is attached -- SQLite will not open a
# database in a directory that does not exist.
RUN mkdir -p /app/data
ENV EXAM_SCHEDULER_DB=/app/data/exam-scheduler.db

# Left as root deliberately. Railway mounts volumes owned by root, so a non-root
# image cannot write to its own database without also setting RAILWAY_RUN_UID=0
# on the service -- a footgun that surfaces as a confusing permission error on
# first deploy. Harden this only alongside that variable.

# Shell form on purpose: PORT is injected at runtime, and exec form would pass
# the literal string "${PORT}" to the JVM.
CMD exec java -XX:MaxRAMPercentage=75 -jar app.jar --server.port=${PORT:-8080}
