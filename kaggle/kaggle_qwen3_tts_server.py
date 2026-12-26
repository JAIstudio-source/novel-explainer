"""
Novel Explainer — Dual-GPU Qwen3-TTS Server (Kaggle T4 x2 / P100 + Cloudflare Tunnel)
--------------------------------------------------------------------------------------
Uses the EXACT same FastAPI (/health + /v1/audio/speech) and Cloudflare Quick Tunnel
method as kaggle_tts_server.py — zero changes needed in the Android app!

CELL 1 (run once per Kaggle session):
    !pip install -q -U qwen-tts soundfile fastapi uvicorn numpy
    !wget -q -nc -O /tmp/cloudflared https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64
    !chmod +x /tmp/cloudflared

CELL 2:
    Run this script. Copy the printed https://xxxx.trycloudflare.com URL into:
    Novel Explainer -> Settings -> Remote GPU Server (Kaggle / Cloudflare) -> Save & Test
"""

import io
import itertools
import os
import re
import subprocess
import threading
import time
from typing import Optional

import numpy as np
import soundfile as sf
import torch
import uvicorn
from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import Response
from pydantic import BaseModel
from qwen_tts import Qwen3TTSModel

# Choose model: "Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice" (best quality)
# or "Qwen/Qwen3-TTS-12Hz-0.6B-CustomVoice" (faster on T4)
MODEL_ID = os.environ.get("QWEN_TTS_MODEL", "Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice")
AUTH_TOKEN = os.environ.get("TTS_AUTH_TOKEN", "").strip()
PORT = int(os.environ.get("TTS_PORT", "8880"))

# Natural narrator instruction applied to every paragraph for consistent audiobook flow
DEFAULT_INSTRUCT = os.environ.get(
    "QWEN_TTS_INSTRUCT",
    "Warm, calm, expressive audiobook narrator with clear diction and natural pauses.",
)


def detect_gpu_count() -> int:
    try:
        out = subprocess.check_output(["nvidia-smi", "-L"], text=True)
        return max(1, len([l for l in out.splitlines() if l.strip().startswith("GPU")]))
    except Exception:
        return 1


num_gpus = detect_gpu_count()
print(f"Detected {num_gpus} GPU(s). Loading {MODEL_ID}...")

workers = []
supported_speakers = []
for gpu_id in range(num_gpus):
    # Use float16 + sdpa (optimal for Kaggle T4 Turing GPUs; no flash-attn needed)
    model = Qwen3TTSModel.from_pretrained(
        MODEL_ID,
        device_map=f"cuda:{gpu_id}",
        dtype=torch.float16,
        attn_implementation="sdpa",
    )
    if not supported_speakers:
        supported_speakers = list(model.get_supported_speakers())
        print(f"Supported speakers: {supported_speakers}")
    print(f"  GPU {gpu_id} ready!")
    workers.append((gpu_id, model, threading.Lock()))

_rr = itertools.count()
_pick_mutex = threading.Lock()


def pick_worker():
    """Grabs an idle GPU immediately for true parallel Dual-T4 execution."""
    with _pick_mutex:
        for gpu_id, model, lock in workers:
            if not lock.locked():
                lock.acquire()
                return gpu_id, model, lock
        gpu_id, model, lock = workers[next(_rr) % len(workers)]
    lock.acquire()
    return gpu_id, model, lock


def map_voice_to_speaker(voice_id: str) -> str:
    """Maps the Android app's voice IDs cleanly to valid Qwen3-TTS speakers."""
    if not supported_speakers:
        return "Ryan"
    # Direct match if user specifies a Qwen3 speaker name
    for s in supported_speakers:
        if s.lower() == (voice_id or "").lower():
            return s

    v = (voice_id or "").lower()
    is_male = v.startswith("am_") or v.startswith("bm_")
    preferred = ["Ryan", "Aiden", "Eric", "Dylan"] if is_male else ["Serena", "Vivian", "Sohee", "Ono_Anna"]
    for p in preferred:
        if p in supported_speakers:
            return p
    return supported_speakers[0]


app = FastAPI(title="Novel Explainer Dual-GPU Qwen3-TTS")


class SpeechRequest(BaseModel):
    model: str = "qwen3-tts"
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
    return {
        "status": "ok",
        "model": MODEL_ID,
        "gpus": len(workers),
        "speakers": supported_speakers,
    }


@app.post("/v1/audio/speech")
def synthesize(req: SpeechRequest, authorization: Optional[str] = Header(default=None)):
    check_auth(authorization)
    text = req.input.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Empty input text")

    speaker = map_voice_to_speaker(req.voice)
    speed = float(req.speed or 0.90)
    instruct = (
        f"{DEFAULT_INSTRUCT} Speak slightly slowly and clearly."
        if speed < 0.93
        else f"{DEFAULT_INSTRUCT} Speak at a brisk, lively pace."
        if speed > 1.07
        else DEFAULT_INSTRUCT
    )

    gpu_id, model, lock = pick_worker()
    t0 = time.time()
    try:
        with torch.inference_mode():
            wavs, sr = model.generate_custom_voice(
                text=text,
                language="English",
                speaker=speaker,
                instruct=instruct,
            )
    finally:
        lock.release()

    elapsed = time.time() - t0
    print(f"[GPU {gpu_id}] {len(text)} chars -> {elapsed:.2f}s (speaker={speaker}, speed={speed:.2f})")

    audio = np.asarray(wavs[0], dtype=np.float32)
    buf = io.BytesIO()
    sf.write(buf, audio, sr, format="WAV", subtype="PCM_16")
    return Response(content=buf.getvalue(), media_type="audio/wav")


if __name__ == "__main__":
    threading.Thread(
        target=lambda: uvicorn.run(app, host="127.0.0.1", port=PORT, log_level="warning"),
        daemon=True,
    ).start()
    time.sleep(2)

    print("Starting Cloudflare Quick Tunnel...")
    proc = subprocess.Popen(
        ["/tmp/cloudflared", "tunnel", "--url", f"http://127.0.0.1:{PORT}"],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    for line in proc.stdout:
        m = re.search(r"https://[a-zA-Z0-9-]+\.trycloudflare\.com", line)
        if m:
            print("\n" + "=" * 60)
            print("PASTE THIS URL INTO NOVEL EXPLAINER SETTINGS:")
            print(m.group(0))
            print("=" * 60 + "\n")
