"""
Kaggle GPU TTS Server for Novel Explainer App
---------------------------------------------
Run this in a Kaggle Notebook with GPU enabled (T4 x2 or P100) and Internet ON.
It starts:
  1. Kokoro 82M neural TTS on CUDA GPU (OpenAI-compatible /v1/audio/speech + /health)
  2. Cloudflare Quick Tunnel exposing a public HTTPS URL

Paste the printed https://xxxx.trycloudflare.com URL into your Android app:
  Settings -> Voice Engine -> Remote GPU Server (Kaggle / Cloudflare) -> Save & Test
"""

# --- Cell 1: Install dependencies (run once per Kaggle session) ---
# !pip install -q "kokoro>=0.9.4" soundfile fastapi uvicorn numpy
# !apt-get -qq update && apt-get -qq install -y espeak-ng
# !wget -q -O /tmp/cloudflared https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64
# !chmod +x /tmp/cloudflared

import io
import os
import re
import subprocess
import threading
import time
from typing import Optional

import numpy as np
import soundfile as sf
import uvicorn
from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import Response
from pydantic import BaseModel
from kokoro import KPipeline

# Optional: set a secret token and paste the same token into the app Settings
AUTH_TOKEN = os.environ.get("TTS_AUTH_TOKEN", "").strip()

# Preload both American & British English pipelines on GPU
print("Loading Kokoro pipelines on GPU...")
PIPELINES = {
    "a": KPipeline(lang_code="a"),  # US English (af_*, am_*)
    "b": KPipeline(lang_code="b"),  # UK English (bf_*, bm_*)
}
SAMPLE_RATE = 24000
print("Kokoro ready!")

app = FastAPI(title="Novel Explainer GPU TTS")


class SpeechRequest(BaseModel):
    model: str = "kokoro"
    input: str
    voice: str = "af_bella"
    speed: float = 0.90
    response_format: str = "wav"


def check_auth(authorization: Optional[str]):
    if not AUTH_TOKEN:
        return
    if authorization != f"Bearer {AUTH_TOKEN}":
        raise HTTPException(status_code=401, detail="Invalid bearer token")


@app.get("/health")
def health(authorization: Optional[str] = Header(default=None)):
    check_auth(authorization)
    return {"status": "ok", "model": "kokoro", "sample_rate": SAMPLE_RATE}


@app.post("/v1/audio/speech")
def synthesize(req: SpeechRequest, authorization: Optional[str] = Header(default=None)):
    check_auth(authorization)
    text = req.input.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Empty input text")

    voice = (req.voice or "af_bella").strip()
    # Map legacy alias smoothly
    if voice == "af":
        voice = "af_heart"
    lang_code = "b" if voice.startswith("b") else "a"
    pipeline = PIPELINES[lang_code]
    safe_speed = max(0.70, min(1.30, float(req.speed or 0.90)))

    chunks = []
    for _, _, audio in pipeline(text, voice=voice, speed=safe_speed):
        if audio is not None and len(audio) > 0:
            chunks.append(np.asarray(audio, dtype=np.float32))

    if not chunks:
        raise HTTPException(status_code=500, detail="Model returned empty audio")

    full_audio = np.concatenate(chunks)
    buf = io.BytesIO()
    sf.write(buf, full_audio, SAMPLE_RATE, format="WAV", subtype="PCM_16")
    return Response(content=buf.getvalue(), media_type="audio/wav")


def start_uvicorn():
    uvicorn.run(app, host="127.0.0.1", port=8880, log_level="warning")


if __name__ == "__main__":
    t = threading.Thread(target=start_uvicorn, daemon=True)
    t.start()
    time.sleep(2)

    print("Starting Cloudflare Quick Tunnel...")
    proc = subprocess.Popen(
        ["/tmp/cloudflared", "tunnel", "--url", "http://127.0.0.1:8880"],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    url_found = False
    for line in proc.stdout:
        print(line, end="")
        if not url_found:
            m = re.search(r"https://[a-zA-Z0-9-]+\.trycloudflare\.com", line)
            if m:
                url_found = True
                print("\n" + "=" * 60)
                print("PASTE THIS URL INTO NOVEL EXPLAINER SETTINGS:")
                print(m.group(0))
                print("=" * 60 + "\n")
