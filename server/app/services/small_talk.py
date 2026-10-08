"""Instant fixed replies for pure greetings, thanks and "my name is X".

Why this exists: a small local model asked to answer "hello" while holding a
block of field data keeps bolting irrigation advice onto the greeting, however
the prompt is worded. These three message shapes need no model at all, so they
get a deterministic reply (instant, and never wrong). Anything that carries a
real question falls through to the LLM — the matching below is deliberately
strict (short messages only) so a question is never swallowed.
"""

import re

_PUNCTUATION = re.compile(r"[\s.,!?;:।'\"“”‘’()\-]+")

_GREETINGS = {
    "hello", "hi", "hey", "hii", "helo", "namaste", "namaskar", "namaskaar", "good morning",
    "good afternoon", "good evening", "good night", "ram ram", "jai hind", "jai kisan",
    "नमस्ते", "नमस्कार", "हेलो", "हैलो", "हाय", "प्रणाम", "राम राम", "सुप्रभात", "शुभ प्रभात",
    "शुभ संध्या", "हॅलो", "हाय", "सुप्रभात",
}
_THANKS = {
    "thanks", "thank you", "thanks a lot", "thank you so much", "thankyou", "thx",
    "धन्यवाद", "शुक्रिया", "आभार", "बहुत धन्यवाद", "धन्यवाद जी", "आभारी आहे", "खूप धन्यवाद", "आभारी",
}

# One greeting word + at most this many extra words ("hello there", "hi sir").
_MAX_GREETING_WORDS = 3

_INTRO = [
    re.compile(r"^(?:my name is|i am|i'm|im|this is)\s+([A-Za-z]{2,30})$", re.IGNORECASE),
    re.compile(r"^मेरा नाम\s+(\S+?)(?:\s+है)?$"),
    re.compile(r"^माझे नाव\s+(\S+?)(?:\s+आहे)?$"),
]

_REPLIES = {
    "greeting": {
        "en": "Hello! I'm your KrishiNirnay farm assistant. How can I help you with your farm today?",
        "hi": "नमस्ते! मैं आपका KrishiNirnay कृषि सहायक हूँ। आज मैं आपके खेत में कैसे मदद कर सकता हूँ?",
        "mr": "नमस्कार! मी तुमचा KrishiNirnay शेती सहाय्यक आहे. आज तुमच्या शेतात मी कशी मदत करू?",
    },
    "thanks": {
        "en": "You're welcome! Ask me anything about your farm, any time.",
        "hi": "आपका स्वागत है! अपने खेत के बारे में कभी भी पूछें।",
        "mr": "आपले स्वागत आहे! तुमच्या शेताबद्दल केव्हाही विचारा.",
    },
    "intro": {
        "en": "Nice to meet you, {name}! How can I help you with your farm today?",
        "hi": "आपसे मिलकर खुशी हुई, {name}! आज मैं आपके खेत में कैसे मदद कर सकता हूँ?",
        "mr": "तुम्हाला भेटून आनंद झाला, {name}! आज तुमच्या शेतात मी कशी मदत करू?",
    },
}


def _words(message: str) -> list[str]:
    return [w for w in _PUNCTUATION.split(message.lower().strip()) if w]


def _is_greeting(words: list[str]) -> bool:
    if not words or len(words) > _MAX_GREETING_WORDS:
        return False
    # "good morning" is two words, so test every prefix, not just the first word
    return any(" ".join(words[:n]) in _GREETINGS for n in range(1, min(len(words), 2) + 1))


def small_talk_reply(message: str, language: str) -> str | None:
    """A fixed reply in [language] when [message] is only a greeting, thanks or an
    introduction; otherwise None (the message goes to the model)."""
    lang = language if language in ("en", "hi", "mr") else "en"
    cleaned = (message or "").strip()
    if not cleaned:
        return None

    words = _words(cleaned)
    if " ".join(words) in _THANKS:
        return _REPLIES["thanks"][lang]
    if _is_greeting(words):
        return _REPLIES["greeting"][lang]

    # Introductions: match on the lightly-cleaned text so the name keeps its case/script.
    spaced = re.sub(r"\s+", " ", cleaned.strip(" .!?।"))
    for pattern in _INTRO:
        match = pattern.match(spaced)
        if match:
            name = match.group(1)
            name = name.capitalize() if name.isascii() else name
            return _REPLIES["intro"][lang].format(name=name)
    return None
