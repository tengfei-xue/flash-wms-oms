# 使用稳定的 JDK 17 官方发行版作为基础镜像
FROM eclipse-temurin:17-jdk-jammy

# 镜像维护人
LABEL maintainer="Tengfei-Xue"

# 时区配置
RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo 'Asia/Shanghai' >/etc/timezone

# 安装字体缓存、locale 与健康检查所需工具
RUN apt-get update \
    && apt-get install -y --no-install-recommends fontconfig locales procps \
    && rm -rf /var/lib/apt/lists/*

# 生成中文 UTF-8 locale
RUN locale-gen zh_CN.UTF-8

# 设置字体权限并刷新缓存
RUN chmod 644 /usr/share/fonts/simsun/SIMSUN.TTC \
    && fc-cache -fv

# 设置字符编码环境变量
ENV LANG="zh_CN.UTF-8" \
    LANGUAGE="zh_CN:zh" \
    LC_ALL="zh_CN.UTF-8"

# 应用工作目录
WORKDIR /flash

# 创建内部日志目录
RUN mkdir -p /logs

# 健康检查：确认 Java 进程已正常启动
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD ps -ef | grep '[j]ava' >/dev/null || exit 1

# 容器启动命令
ENTRYPOINT ["java", "-server", "-Xms512M", "-Xmx1024M", \
           "-Duser.timezone=Asia/Shanghai", \
           "-Dfile.encoding=UTF-8", \
           "-Dsun.java2d.fontpath=/usr/share/fonts/simsun:/usr/share/fonts", \
           "-jar", "/flash/app.jar"]