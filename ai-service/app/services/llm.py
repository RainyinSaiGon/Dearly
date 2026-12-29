"""Structured intent routing with an OpenAI-backed and deterministic path."""

import json
import logging
import os
import re
import threading
import unicodedata
from difflib import SequenceMatcher
from typing import Any

logger = logging.getLogger(__name__)

PROTECTED_INTENTS = {"CALL_CONTACT", "MARK_TAKEN", "UPDATE_SETTINGS"}
KNOWN_INTENTS = PROTECTED_INTENTS | {
    "ASK_DATE",
    "ASK_TIME",
    "CHECK_MEDICATIONS",
    "GREETING",
    "UNKNOWN",
}

SYSTEM_PROMPT = """You classify Vietnamese elder-care voice requests.
Return JSON with exactly: display_transcript, intent, entities, response_text.
Allowed intents: ASK_TIME, ASK_DATE, CHECK_MEDICATIONS, CALL_CONTACT,
MARK_TAKEN, UPDATE_SETTINGS, GREETING, UNKNOWN.
Never claim an action was completed. Keep response_text short and respectful.
For display_transcript, correct only obvious Vietnamese punctuation, capitalization,
diacritics, and unambiguous speech-recognition spelling errors. Never invent, remove,
or change the meaning of words; when uncertain, return the original wording. Never
translate the transcript or replace it with words from another language.
For CALL_CONTACT extract contact_name. For MARK_TAKEN extract medication_name when spoken.
MARK_TAKEN is only for a statement that a dose was taken. A question or denial about
taking medicine, such as "Tôi đã uống thuốc chưa?", is CHECK_MEDICATIONS."""


class LLMService:
    _instance: "LLMService | None" = None
    _lock = threading.Lock()

    def __init__(self, client: Any | None = None) -> None:
        self._client = client

    @classmethod
    def shared(cls) -> "LLMService":
        if cls._instance is None:
            with cls._lock:
                if cls._instance is None:
                    cls._instance = cls()
        return cls._instance

    async def classify_intent(self, transcript: str) -> dict[str, Any]:
        transcript = transcript.strip()
        if not transcript:
            raise ValueError("transcript is required")
        result = None
        if os.getenv("OPENAI_API_KEY", "").strip():
            result = await self._classify_with_openai(transcript)
        if result is None:
            result = classify_locally(transcript)
        intent = str(result.get("intent", "UNKNOWN")).upper()
        if intent not in KNOWN_INTENTS:
            intent = "UNKNOWN"
        if intent == "MARK_TAKEN" and not confirms_dose(transcript):
            # Holds for OpenAI's answers too.
            result = _result("CHECK_MEDICATIONS", {})
            intent = "CHECK_MEDICATIONS"
        entities = result.get("entities")
        if not isinstance(entities, dict):
            entities = {}
        response_text = str(result.get("response_text", "")).strip()
        if not response_text:
            response_text = local_response(intent, entities)
        display_transcript = safe_display_transcript(
            transcript,
            str(result.get("display_transcript", transcript)).strip(),
        )
        return {
            "display_transcript": display_transcript,
            "intent": intent,
            "entities": entities,
            "requires_sv": intent in PROTECTED_INTENTS,
            "response_text": response_text,
        }

    async def _classify_with_openai(self, transcript: str) -> dict[str, Any] | None:
        try:
            if self._client is None:
                from openai import AsyncOpenAI

                self._client = AsyncOpenAI(api_key=os.environ["OPENAI_API_KEY"])
            response = await self._client.chat.completions.create(
                model=os.getenv("OPENAI_INTENT_MODEL", "gpt-4o-mini"),
                messages=[
                    {"role": "system", "content": SYSTEM_PROMPT},
                    {"role": "user", "content": transcript},
                ],
                response_format={"type": "json_object"},
                temperature=0,
            )
            content = response.choices[0].message.content or "{}"
            parsed = json.loads(content)
            return parsed if isinstance(parsed, dict) else None
        except Exception:
            # Any OpenAI failure must fall back to the local classifier.
            logger.exception("OpenAI intent request failed; using the local classifier")
            return None


def safe_display_transcript(transcript: str, candidate: str) -> str:
    """Permit small Vietnamese corrections, but reject translations or rewrites."""
    if not candidate or len(candidate) > len(transcript) * 2:
        return transcript
    if any(character.isalpha() and "LATIN" not in unicodedata.name(character, "") for character in candidate):
        return transcript

    original_words = _normalized_words(transcript)
    candidate_words = _normalized_words(candidate)
    if not original_words or not candidate_words:
        return transcript
    shared_words = set(original_words) & set(candidate_words)
    similar_enough = SequenceMatcher(
        None,
        " ".join(original_words),
        " ".join(candidate_words),
    ).ratio() >= 0.7
    if not shared_words and not similar_enough:
        return transcript
    if any(word.isdigit() and word not in candidate_words for word in original_words):
        return transcript
    return candidate


def _normalized_words(value: str) -> list[str]:
    normalized = unicodedata.normalize("NFD", value.casefold()).replace("đ", "d")
    without_accents = "".join(character for character in normalized if not unicodedata.combining(character))
    return re.findall(r"[a-z0-9]+", without_accents)


# Whole words that turn "đã uống" into a question, a denial or a condition.
# Missing a confirmation only means asking again; inventing one is unsafe.
NOT_A_CONFIRMATION = (
    "chưa", "không", "chẳng", "đừng", "quên", "đâu", "nếu", "hay",
    "ai", "gì", "nào", "mấy", "bao nhiêu", "bao giờ", "sao", "phải chăng",
)
QUESTION_ENDINGS = (" à", " hả", " nhỉ", " ư")
TAKEN_PHRASES = ("đã uống", "uống xong", "đánh dấu thuốc")
CALL_REQUEST = re.compile(
    r"^(?:(?:dearly|ơi|hãy|làm ơn|xin|nhờ|giúp|cho|tôi|bác|ông|bà|mình|muốn|cần) )*"
    r"gọi (?!là\b|tên\b|món\b)"
)
CALL_PREFIX = re.compile(r"\bgọi (?:(?:điện thoại|điện|video|cho|tới|đến) )*(.+)$")
FILLER_ENDING = re.compile(r"(?:^| )(?:rồi|xong|nhé|nha|ạ|đi|với|giúp tôi|giùm tôi|được không)$")


def classify_locally(transcript: str) -> dict[str, Any]:
    text = _plain(transcript)
    if _has(text, *TAKEN_PHRASES):
        if not confirms_dose(transcript):
            return _result("CHECK_MEDICATIONS", {})
        medication = _medication_name(text)
        return _result("MARK_TAKEN", {"medication_name": medication} if medication else {})
    if _has(text, "đừng gọi", "không gọi", "chưa gọi", "ai gọi"):
        return _result("UNKNOWN", {})
    if _has(text, "gọi cho", "gọi điện", "gọi video", "video call") or CALL_REQUEST.match(text):
        match = CALL_PREFIX.search(text)
        contact = _without_fillers(match.group(1)) if match else ""
        return _result("CALL_CONTACT", {"contact_name": contact} if contact else {})
    if _has(text, "cài đặt", "âm lượng", "ngôn ngữ", "giao diện"):
        return _result("UPDATE_SETTINGS", {})
    asks_time = _has(text, "mấy giờ", "bao nhiêu giờ", "giờ hiện tại")
    # Before the time and date, so that "Mấy giờ uống thuốc?" reads the schedule.
    if _has(text, "thuốc") or (asks_time and _has(text, "uống")):
        return _result("CHECK_MEDICATIONS", {})
    if asks_time:
        return _result("ASK_TIME", {})
    if _has(text, "hôm nay ngày", "hôm nay là ngày", "ngày mấy", "ngày bao nhiêu", "thứ mấy"):
        return _result("ASK_DATE", {})
    if _has(text, "xin chào", "chào dearly", "chào bạn"):
        return _result("GREETING", {})
    return _result("UNKNOWN", {})


def confirms_dose(transcript: str) -> bool:
    """False for questions and denials such as "Tôi đã uống thuốc chưa?"."""
    text = _plain(transcript)
    return not (
        "?" in transcript or _has(text, *NOT_A_CONFIRMATION) or text.endswith(QUESTION_ENDINGS)
    )


def local_response(intent: str, entities: dict[str, Any]) -> str:
    responses = {
        "ASK_TIME": "Tôi sẽ đọc giờ hiện tại cho bác.",
        "ASK_DATE": "Tôi sẽ đọc ngày hôm nay cho bác.",
        "CHECK_MEDICATIONS": "Tôi sẽ kiểm tra lịch thuốc hôm nay.",
        "CALL_CONTACT": "Bác vui lòng xác minh giọng nói trước khi gọi.",
        "MARK_TAKEN": "Bác vui lòng xác minh giọng nói để xác nhận liều thuốc.",
        "UPDATE_SETTINGS": "Bác vui lòng xác minh giọng nói trước khi đổi cài đặt.",
        "GREETING": "Chào bác, Dearly đang lắng nghe.",
        "UNKNOWN": "Tôi chưa hiểu rõ. Bác vui lòng nói lại nhé.",
    }
    return responses.get(intent, responses["UNKNOWN"])


def _result(intent: str, entities: dict[str, str]) -> dict[str, Any]:
    return {
        "intent": intent,
        "entities": entities,
        "response_text": local_response(intent, entities),
    }


def _plain(transcript: str) -> str:
    text = unicodedata.normalize("NFC", transcript).casefold()
    return " ".join(re.sub(r"[.,!?;:…\"“”]+(?=\s|$)|[\"“”]", " ", text).split())


def _has(text: str, *phrases: str) -> bool:
    return any(f" {phrase} " in f" {text} " for phrase in phrases)


def _medication_name(text: str) -> str:
    tail = re.split(r"\b(?:đã uống|uống xong|đánh dấu)\b", text)[-1]
    return _without_fillers(re.split(r"\bthuốc\b", tail)[-1])


def _without_fillers(text: str) -> str:
    text = text.strip()
    while match := FILLER_ENDING.search(text):
        text = text[: match.start()]
    return text
