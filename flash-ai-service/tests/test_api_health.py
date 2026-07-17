from fastapi.testclient import TestClient

from main import create_app


def test_health():
    client = TestClient(create_app())
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "UP"


def test_rag_accepts_order_no_camel_case():
    """请求体契约：orderNo（camelCase）必须可解析。"""
    from app.schemas.rag import RagSuggestRequest

    req = RagSuggestRequest.model_validate(
        {"orderNo": "ORD001", "complaint": "配送延迟"}
    )
    assert req.order_no == "ORD001"
