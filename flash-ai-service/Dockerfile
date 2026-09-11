# flash-ai-service
# 国内构建务必用本文件（阿里云 PyPI），否则 chromadb/langchain 依赖会下很久
FROM python:3.11-slim

LABEL maintainer="Tengfei-Xue"
LABEL project="flash-wms-oms"

WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    TZ=Asia/Shanghai \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    PIP_DEFAULT_TIMEOUT=300 \
    PIP_INDEX_URL=https://mirrors.aliyun.com/pypi/simple/ \
    PIP_TRUSTED_HOST=mirrors.aliyun.com \
    PIP_RETRIES=5

RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime 2>/dev/null || true \
    && echo 'Asia/Shanghai' >/etc/timezone 2>/dev/null || true \
    && pip config set global.index-url https://mirrors.aliyun.com/pypi/simple/ \
    && pip config set global.trusted-host mirrors.aliyun.com

COPY requirements.txt .

# 运行镜像不装 pytest；prefer-binary 减少编译
RUN grep -vE '^(pytest|pytest-asyncio)' requirements.txt > /tmp/req.txt \
    && pip install --no-cache-dir --prefer-binary -r /tmp/req.txt \
    && rm -f /tmp/req.txt

COPY . .
RUN mkdir -p /app/data/chroma_sop

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=10s --start-period=40s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health')"

CMD ["python", "-m", "uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
