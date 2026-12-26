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

# On Vercel the container stops after five idle minutes and starts again on the
# next request, so a start is paid for often: in the student's wait, and in CPU
# time, of which the free plan includes four hours a month. Measured on one
# core, starting took 15 s of CPU with the JVM's defaults. These flags bring it
# to about 7 s and the archive below to about 3.5 s:
#
#   TieredStopAtLevel=1  only the quick compiler; the optimising one costs more
#                        CPU than a service this small ever earns back.
#   UseSerialGC          one collector thread on a heap this size.
#
# The same flags go to the training run and the real one, so the archive
# matches the JVM that reads it.
ENV JAVA_FLAGS="-XX:MaxRAMPercentage=75 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC"

# Unpacked rather than run as one jar: the class-data archive records a plain
# classpath, which it checks on every start.
COPY --from=build /build/target/*.jar /tmp/app.jar
RUN java -Djarmode=tools -jar /tmp/app.jar extract --destination /app \
 && rm /tmp/app.jar

# A training run: start the app once, as far as a loaded timetable and a
# listening server, and save every class it loaded. Later starts map that file
# instead of finding, reading and checking each class again. A stale or
# mismatched archive is ignored with a warning, never an error.
RUN java $JAVA_FLAGS -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh \
      -jar app.jar --server.port=0

# Nothing is written to disk -- the timetable is read from the jar into memory
# and an upload stays in memory too -- so there is no volume to mount and no
# reason to run as root. Not root also means no port below 1024, which is why
# Vercel needs PORT=8080 set (see DEPLOY.md).
RUN useradd --system --create-home --uid 10001 app
USER app

# Shell form on purpose: PORT and JAVA_FLAGS are read at runtime, and exec form
# would pass the literal strings to the JVM.
CMD exec java $JAVA_FLAGS -XX:SharedArchiveFile=app.jsa -jar app.jar --server.port=${PORT:-8080}
