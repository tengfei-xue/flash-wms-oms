# Java 业务服务共用运行镜像（Gateway / Auth / OMS / WMS / Admin）
# 说明：服务器外网拉镜像/apt 不可用时，依赖本机已有 eclipse-temurin:17-jre
# （可先执行: docker tag eclipse-temurin:17-jre eclipse-temurin:17-jre-jammy）
FROM eclipse-temurin:17-jre-jammy

LABEL maintainer="Tengfei-Xue"
LABEL project="flash-wms-oms"

# 不在构建期 apt-get（外网 TLS/代理异常时会失败）；本机 temurin 镜像已含 ps/curl
ENV LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    TZ=Asia/Shanghai \
    JAVA_OPTS="-Xms256M -Xmx512M"

WORKDIR /flash
RUN mkdir -p /logs \
    && ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo 'Asia/Shanghai' >/etc/timezone

HEALTHCHECK --interval=30s --timeout=10s --start-period=90s --retries=3 \
    CMD ps -ef | grep '[j]ava' >/dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java -server $JAVA_OPTS -Duser.timezone=Asia/Shanghai -Dfile.encoding=UTF-8 -jar /flash/app.jar"]
