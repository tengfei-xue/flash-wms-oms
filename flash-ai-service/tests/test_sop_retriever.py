from app.rag.sop_retriever import retrieve_sop


def test_retrieve_sop_weather():
    docs = [
        {
            "id": "sop_weather_delay",
            "title": "天气原因配送延迟",
            "tags": ["天气", "延迟"],
            "content": "极端天气导致配送延迟",
        },
        {
            "id": "sop_refund",
            "title": "退款政策",
            "tags": ["退款"],
            "content": "退款流程说明",
        },
    ]
    hits = retrieve_sop("天气原因配送延迟", docs)
    assert hits[0]["id"] == "sop_weather_delay"


def test_retrieve_sop_no_hit_returns_empty():
    """无命中不得硬塞第一篇 SOP。"""
    docs = [
        {"id": "a", "title": "A", "tags": [], "content": "x"},
        {"id": "b", "title": "B", "tags": [], "content": "y"},
    ]
    hits = retrieve_sop("完全不相关的内容", docs)
    assert hits == []
