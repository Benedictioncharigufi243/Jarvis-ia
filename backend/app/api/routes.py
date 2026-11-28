from fastapi import APIRouter, Depends, HTTPException
from app.core.auth import require_jarvis_token
from app.schemas.chat import ChatRequest, ChatResponse
from app.services.chat_service import process_chat

router = APIRouter()


@router.post("/chat", response_model=ChatResponse, dependencies=[Depends(require_jarvis_token)])
async def chat(payload: ChatRequest):
    try:
        return ChatResponse(**await process_chat(payload.message, payload.conversation_id))
    except RuntimeError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=502, detail="Le service IA est momentanément indisponible.") from exc
