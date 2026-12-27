# syntax=docker/dockerfile:1
FROM ghcr.io/cirruslabs/android-sdk:36 AS build
# The server sometimes answers 403 for a moment, and a plain --retry gives up on that. The waits add up to a minute.
RUN curl -fsSL --retry 6 --retry-all-errors -o /tmp/gradle.zip https://services.gradle.org/distributions/gradle-8.14.3-bin.zip \
    && unzip -q /tmp/gradle.zip -d /opt && rm /tmp/gradle.zip
ARG VERSION=0
ARG VERSION_CODE=1
ARG TASKS="testStableReleaseUnitTest assembleRelease"
ARG ABIS=arm64-v8a
ARG RELEASES=
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle,sharing=locked --mount=type=secret,id=keystore,target=/run/secrets/keystore \
    --mount=type=secret,id=keystore_password,env=KEYSTORE_PASSWORD \
    if [ -s /run/secrets/keystore ]; then export KEYSTORE=/run/secrets/keystore; fi; \
    /opt/gradle-8.14.3/bin/gradle --no-daemon --console=plain -PnbtVersion="$VERSION" -PnbtVersionCode="$VERSION_CODE" \
        -PnbtAbis="$ABIS" ${RELEASES:+-PnbtReleases="$RELEASES"} $TASKS \
    && mkdir /out && cd app/build/outputs/apk \
    && for apk in */*/*.apk; do \
        name=$(basename "$apk" .apk | sed -e 's/^app/nbt-update/' -e 's/-stable//' -e 's/-release//'); \
        cp "$apk" "/out/$name.apk"; done

FROM scratch
COPY --from=build /out/ /
