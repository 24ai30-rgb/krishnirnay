"""Pure greetings / thanks / "my name is X" get an instant fixed reply instead of
going to the LLM — a 4B model keeps bolting irrigation advice onto "hello"."""
import json
from unittest.mock import AsyncMock, patch

from fastapi.testclient import TestClient

from app.config import get_settings
from app.main import app
from app.services.small_talk import small_talk_reply

client = TestClient(app)


def _headers():
    return {"X-API-Key": get_settings().api_key}


def test_english_greetings_get_a_greeting_back():
    for message in ["hello", "Hello!", "hi", "  HEY  ", "good morning", "namaste", "hello there", "hi sir"]:
        reply = small_talk_reply(message, "en")
        assert reply is not None, message
        assert "How can I help" in reply


def test_hindi_and_marathi_greetings_reply_in_the_app_language():
    assert "कैसे मदद" in small_talk_reply("नमस्ते", "hi")
    assert "मदत" in small_talk_reply("नमस्कार", "mr")
    # greeting in one language while the app is set to another still answers in the app language
    assert "कैसे मदद" in small_talk_reply("hello", "hi")


def test_thanks_gets_a_you_are_welcome():
    assert "welcome" in small_talk_reply("thank you", "en").lower()
    assert "welcome" in small_talk_reply("Thanks!", "en").lower()
    assert "स्वागत" in small_talk_reply("धन्यवाद", "hi")
    assert "स्वागत" in small_talk_reply("धन्यवाद", "mr")


def test_introducing_yourself_uses_the_name():
    assert "Rayyaan" in small_talk_reply("my name is rayyaan", "en")
    assert "Rayyaan" in small_talk_reply("I am Rayyaan", "en")
    assert "रामू" in small_talk_reply("मेरा नाम रामू है", "hi")
    assert "रामू" in small_talk_reply("माझे नाव रामू आहे", "mr")


def test_real_questions_are_never_swallowed():
    for message in [
        "hello how should I irrigate today",
        "hi what is the soil moisture",
        "should I irrigate today?",
        "How to protect soybean from yellow mosaic virus?",
        "thank you but my crop is yellow what to do",
        "my name is rayyaan and my crop has pests",
        "",
        "   ",
    ]:
        assert small_talk_reply(message, "en") is None, message


def test_chat_endpoint_answers_hello_without_calling_the_model():
    mock_generate = AsyncMock()
    with patch("app.routers.local_llm.generate", new=mock_generate):
        response = client.post(
            "/v1/local-llm/chat",
            json={"message": "hello", "context": {"language": "en", "crop": "Soybean", "soil_moisture_pct": 21}},
            headers=_headers(),
        )
    body = response.json()
    assert response.status_code == 200
    assert body["success"] is True
    assert "How can I help" in body["answer"]
    mock_generate.assert_not_called()


def test_stream_endpoint_answers_hello_without_calling_the_model():
    mock_stream = AsyncMock()
    with patch("app.routers.local_llm.stream_generate", new=mock_stream):
        response = client.post(
            "/v1/local-llm/chat/stream",
            json={"message": "hello", "context": {"language": "en"}},
            headers=_headers(),
        )
    events = [json.loads(line) for line in response.text.splitlines() if line.strip()]
    final = events[-1]
    assert final["done"] is True and final["success"] is True
    assert "How can I help" in final["answer"]
    mock_stream.assert_not_called()
