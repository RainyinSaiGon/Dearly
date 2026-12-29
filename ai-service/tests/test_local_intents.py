"""Phrases the local classifier must understand when OpenAI is unavailable."""

import json
import unicodedata
from types import SimpleNamespace

import pytest

from app.services.llm import LLMService, classify_locally


@pytest.mark.parametrize(
    "transcript",
    [
        "Tôi đã uống thuốc chưa?",
        "tôi đã uống thuốc chưa",
        "Tôi đã uống Amlodipine chưa",
        "Tôi chưa uống thuốc",
        "Tôi vẫn chưa uống xong thuốc",
        "Tôi không nhớ đã uống thuốc",
        "Hôm nay tôi đã uống thuốc gì",
        "Tôi đã uống thuốc rồi à",
        "Tôi đã uống thuốc rồi?",
        "Tôi đã uống thuốc đâu",
        "Đừng đánh dấu thuốc",
        "Mấy giờ uống thuốc?",
        "Mấy giờ tôi uống Amlodipine",
        "Hôm nay có thuốc gì",
    ],
)
def test_medicine_questions_and_denials_only_read_the_schedule(transcript):
    assert classify_locally(transcript)["intent"] == "CHECK_MEDICATIONS"
    decomposed = unicodedata.normalize("NFD", transcript)
    assert classify_locally(decomposed)["intent"] == "CHECK_MEDICATIONS"


@pytest.mark.parametrize(
    ("transcript", "medication"),
    [
        ("Tôi đã uống thuốc huyết áp", "huyết áp"),
        ("Tôi đã uống thuốc Amlodipine rồi.", "amlodipine"),
        ("Tôi đã uống Amlodipine rồi ạ", "amlodipine"),
        ("À, tôi uống xong thuốc rồi", None),
        ("Tôi đã uống thuốc rồi", None),
        ("Tôi đã uống 1 viên thuốc Vitamin D 2.5mg", "vitamin d 2.5mg"),
    ],
)
def test_statements_confirm_the_named_medicine(transcript, medication):
    result = classify_locally(transcript)

    assert result["intent"] == "MARK_TAKEN"
    assert result["entities"].get("medication_name") == medication


@pytest.mark.parametrize(
    ("transcript", "contact"),
    [
        ("Gọi con Lan", "con lan"),
        ("Dearly ơi, gọi con Lan giúp tôi nhé", "con lan"),
        ("Tôi muốn gọi điện cho Minh", "minh"),
        ("Gọi video cho cháu Hoa", "cháu hoa"),
        ("Gọi cho Lan được không?", "lan"),
    ],
)
def test_call_requests_name_the_contact(transcript, contact):
    result = classify_locally(transcript)

    assert result["intent"] == "CALL_CONTACT"
    assert result["entities"] == {"contact_name": contact}


@pytest.mark.parametrize(
    ("transcript", "intent"),
    [
        ("Hôm nay là ngày mấy", "ASK_DATE"),
        ("Hôm nay ngày bao nhiêu?", "ASK_DATE"),
        ("Hôm nay thứ mấy", "ASK_DATE"),
        ("Bây giờ là mấy giờ rồi?", "ASK_TIME"),
        ("Đừng gọi cho Lan", "UNKNOWN"),
        ("Cái này gọi là gì", "UNKNOWN"),
        ("Tăng âm lượng", "UPDATE_SETTINGS"),
        ("Xin chào", "GREETING"),
        ("Tôi muốn ăn phở", "UNKNOWN"),
    ],
)
def test_other_phrases(transcript, intent):
    assert classify_locally(transcript)["intent"] == intent


@pytest.mark.asyncio
@pytest.mark.parametrize(
    ("transcript", "intent"),
    [("Tôi đã uống thuốc chưa?", "CHECK_MEDICATIONS"), ("Tôi đã uống thuốc", "MARK_TAKEN")],
)
async def test_openai_cannot_turn_a_question_into_a_confirmation(monkeypatch, transcript, intent):
    monkeypatch.setenv("OPENAI_API_KEY", "test")
    answer = json.dumps({"intent": "MARK_TAKEN", "response_text": "Xác nhận nhé."})

    async def create(**_kwargs):
        return SimpleNamespace(choices=[SimpleNamespace(message=SimpleNamespace(content=answer))])

    client = SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))
    result = await LLMService(client).classify_intent(transcript)

    assert result["intent"] == intent
    assert result["requires_sv"] is (intent == "MARK_TAKEN")
    assert ("Xác nhận" in result["response_text"]) is (intent == "MARK_TAKEN")
