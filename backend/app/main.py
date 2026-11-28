from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from app.core.config import get_settings
from app.database.mongo import connect_to_mongo, close_mongo_connection
from app.api.routes import router

settings = get_settings()


@asynccontextmanager
async def lifespan(app: FastAPI):
    try:
        await connect_to_mongo()
    except Exception as exc:
        print(f"[JARVIS] Connexion MongoDB indisponible : {exc}")
    yield
    await close_mongo_connection()


app = FastAPI(title=settings.app_name, version="0.1.0", lifespan=lifespan)
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.allowed_origins,
    allow_credentials=False,
    allow_methods=["GET", "POST"],
    allow_headers=["Authorization", "Content-Type"],
)
app.include_router(router, prefix=settings.api_prefix)


@app.get("/")
async def root():
    return {"name": "JARVIS", "status": "online", "version": "0.1.0"}


@app.get("/health")
async def health():
    return {"status": "ok"}
