"""Minimal FastAPI entrypoint for the debate analysis AI service."""

from fastapi import FastAPI


app = FastAPI(
    title="Debate Analysis AI API",
    description="AI-based debate analysis and feedback service.",
    version="0.1.0",
)


@app.get("/", tags=["health"])
async def root() -> dict[str, str]:
    """Return a human-readable liveness response."""
    return {"message": "Debate Analysis AI API is running."}


@app.get("/health", tags=["health"])
async def health_check() -> dict[str, str]:
    """Return a machine-readable liveness response."""
    return {"status": "ok"}


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="0.0.0.0", port=8000)
