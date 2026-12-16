FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf AS build
WORKDIR /src/backend
COPY . /src/
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon :mock-payment:bootJar && \
    java -Djarmode=tools -jar mock-payment/build/libs/mock-payment.jar extract --layers --destination /layers

FROM eclipse-temurin:21-jre-noble@sha256:000fd431958bc81a24abe1e8e5f0f0fd3ae365a594bd50aadb20696805f9408c
WORKDIR /app
# Remote ADD verifies the pinned agent without a runtime downloader.
# hadolint ignore=DL3020
ADD --chmod=0444 --checksum=sha256:5f9d1f10056ed2b246fbb19543519b8066cda23d6aff19022dbdb84402d6c3ab https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/v2.33.0/opentelemetry-javaagent.jar /opt/otel.jar
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError" SERVER_ADDRESS=0.0.0.0
ARG GIT_SHA
ARG CREATED
LABEL org.opencontainers.image.revision=$GIT_SHA \
      org.opencontainers.image.source="https://github.com/hungtd92/ticketbox-clone" \
      org.opencontainers.image.created=$CREATED
ENV APP_VERSION=$GIT_SHA
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "mock-payment.jar"]
