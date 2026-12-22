# Traveling Trivia headless room server.
# Build from the repository root:
#   docker build -f server/Dockerfile -t traveling-trivia-server .
#   docker run --rm -p 47600:47600 traveling-trivia-server

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY core core
COPY server server
# The server needs only :core and :server. Leaving the Android modules out of the build means the
# image needs neither their sources nor an Android SDK.
RUN sed -i 's/^include(.*/include(":core", ":server")/' settings.gradle.kts \
    && grep -q '^include(":core", ":server")$' settings.gradle.kts \
    && ./gradlew --no-daemon :server:installDist

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S trivia && adduser -S trivia -G trivia
COPY --from=build /src/server/build/install/server /app
USER trivia
ENV PORT=47600
EXPOSE 47600
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s \
    CMD wget -q -O /dev/null "http://127.0.0.1:${PORT}/health" || exit 1
ENTRYPOINT ["/app/bin/server"]
