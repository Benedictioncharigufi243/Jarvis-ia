from datetime import datetime, timezone
from uuid import uuid4
from openai import AsyncOpenAI

from app.core.config import get_settings
from app.database.mongo import get_database
from app.services.model_router import choose_model


SYSTEM_PROMPT = """
Tu es JARVIS, un assistant personnel intelligent, méthodique et fiable.
Tu réponds principalement en français, sauf si l'utilisateur demande une autre langue.
Tu distingues les faits certains des hypothèses. Tu n'affirmes jamais avoir effectué
une action externe si tu ne l'as pas réellement exécutée. Tu demandes une autorisation
avant toute action sensible ou irréversible. Dans cette première version, tu ne disposes
pas encore d'outils externes : explique clairement cette limite si nécessaire.
"""


async def process_chat(message: str, conversation_id: str | None) -> dict:
    settings = get_settings()

    if not settings.gemini_api_key:
        raise RuntimeError(
            "GEMINI_API_KEY n'est pas configurée dans backend/.env"
        )

    model, mode = choose_model(message)

    client = AsyncOpenAI(
        api_key=settings.gemini_api_key,
        base_url=settings.gemini_base_url,
    )

    db = get_database()
    conversation_id = conversation_id or str(uuid4())

    history = []

    if db is not None:
        document = await db.conversations.find_one(
            {"_id": conversation_id}
        )
        if document:
            history = document.get("messages", [])[-12:]

    messages = [
        {"role": "system", "content": SYSTEM_PROMPT}
    ]

    for item in history:
        if (
            item.get("role") in ("user", "assistant")
            and isinstance(item.get("content"), str)
        ):
            messages.append({
                "role": item["role"],
                "content": item["content"]
            })

    messages.append({
        "role": "user",
        "content": message
    })

    response = await client.chat.completions.create(
        model=model,
        messages=messages,
        temperature=0.7,
    )

    reply = (
        response.choices[0].message.content
        or "Je n'ai pas pu produire de réponse."
    )

    if db is not None:
        now = datetime.now(timezone.utc)

        await db.conversations.update_one(
            {"_id": conversation_id},
            {
                "$setOnInsert": {"created_at": now},
                "$set": {"updated_at": now},
                "$push": {
                    "messages": {
                        "$each": [
                            {
                                "role": "user",
                                "content": message,
                                "created_at": now
                            },
                            {
                                "role": "assistant",
                                "content": reply,
                                "created_at": now
                            },
                        ],
                        "$slice": -100
                    }
                },
            },
            upsert=True,
        )

    return {
        "conversation_id": conversation_id,
        "reply": reply,
        "model_used": model,
        "mode": mode
    }