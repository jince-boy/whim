# syntax=docker/dockerfile:1
ARG MAVEN_IMAGE=maven:3.10.0-eclipse-temurin-25-noble
ARG JAVA_IMAGE=eclipse-temurin:25-jre-noble

FROM ${MAVEN_IMAGE} AS build
WORKDIR /workspace
# 从仓库根目录构建，根 POM 需要能够解析全部生产模块。
COPY pom.xml ./
COPY whim-framework ./whim-framework
COPY whim-modules ./whim-modules
COPY whim-start ./whim-start
COPY whim-extend ./whim-extend
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    timeout 1200 mvn --batch-mode --no-transfer-progress \
    -Pprod -pl whim-extend/whim-snailjob-server -am -Dmaven.test.skip=true package \
    && cp whim-extend/whim-snailjob-server/target/whim-snailjob-server-*.jar /app.jar

FROM ${JAVA_IMAGE} AS runtime
WORKDIR /app
# Compose 首次运行时使用 setpriv 降权，直接运行镜像时目录也必须可写。
RUN if ! command -v setpriv >/dev/null; then \
        apt-get update && apt-get install -y --no-install-recommends util-linux && rm -rf /var/lib/apt/lists/*; \
    fi && install -d -m 0700 -o 10001 -g 10001 /opt/data/keys/snail-job
COPY --from=build --chown=10001:10001 /app.jar ./app.jar
ENV TZ=Asia/Shanghai \
    SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65.0 -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8"
USER 10001:10001
EXPOSE 8800 17888
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
