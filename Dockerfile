# Gradle init scripts for the build. Empty by default; CI replaces it through the gradle-init
# build context to resolve dependencies from a Maven Central mirror.
FROM scratch AS gradle-init

FROM --platform=$BUILDPLATFORM eclipse-temurin:17-jdk-noble AS build

COPY --chown=gradle:gradle . /build
WORKDIR /build

ARG VERSION_TAG
RUN --mount=type=bind,from=gradle-init,target=/root/.gradle/init.d \
    ./gradlew shadowJar \
    --no-daemon \
    -Prelease.forceVersion="${VERSION_TAG%-SNAPSHOT}"


FROM --platform=$TARGETPLATFORM eclipse-temurin:17-jdk-noble AS runtime
COPY --from=build /build/cli/build/libs/gtfs-validator-*-cli.jar /gtfs-validator-cli.jar
WORKDIR /

ARG VERSION_TAG
ENV VERSION_TAG=$VERSION_TAG
ENTRYPOINT [ "java", "-jar", "gtfs-validator-cli.jar" ]
