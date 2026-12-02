from app.core.config import get_settings


def choose_model(message: str) -> tuple[str, str]:
    settings = get_settings()

    advanced_signals = (
        "analyse approfondie", "planifie", "architecture", "débogue",
        "compare en détail", "raisonne", "stratégie", "projet complexe",
    )

    advanced = (
        len(message) > 1200
        or any(x in message.lower() for x in advanced_signals)
    )

    model = (
        settings.gemini_model_advanced
        if advanced
        else settings.gemini_model_fast
    )

    mode = "advanced" if advanced else "fast"

    if not model:
        raise RuntimeError(
            f"Modèle Gemini du mode {mode} non configuré. "
            "Renseigne GEMINI_MODEL_FAST et "
            "GEMINI_MODEL_ADVANCED dans backend/.env."
        )

    return model, mode