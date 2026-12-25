"""
Novel Explainer — Dual-GPU TTS Server (Kaggle T4 x2 / P100 + Cloudflare Tunnel)
-------------------------------------------------------------------------------
Python 3.13 compatible! Uses kokoro-onnx + onnxruntime-gpu (NO spacy / misaki).

CELL 1 (run once per Kaggle session, then Restart kernel only if needed):
    !pip install -q kokoro-onnx soundfile fastapi uvicorn numpy
    !pip uninstall -y -q onnxruntime
    !pip install -q --no-deps --force-reinstall onnxruntime-gpu
    !wget -q -nc -O /tmp/kokoro-v1.0.onnx https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/kokoro-v1.0.onnx
    !wget -q -nc -O /tmp/voices-v1.0.bin https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/voices-v1.0.bin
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

import onnxruntime as ort
import soundfile as sf
import uvicorn
from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import Response
from kokoro_onnx import Kokoro
from pydantic import BaseModel

AUTH_TOKEN = os.environ.get("TTS_AUTH_TOKEN", "").strip()
PORT = int(os.environ.get("TTS_PORT", "8880"))


def detect_gpu_count() -> int:
    try:
        out = subprocess.check_output(["nvidia-smi", "-L"], text=True)
        return max(1, len([l for l in out.splitlines() if l.strip().startswith("GPU")]))
    except Exception:
        return 1


num_gpus = detect_gpu_count()
print(f"Detected {num_gpus} GPU(s). Loading Kokoro v1.0 ONNX sessions...")

workers = []
for gpu_id in range(num_gpus):
    sess = ort.InferenceSession(
        "/tmp/kokoro-v1.0.onnx",
        providers=[
            ("CUDAExecutionProvider", {"device_id": gpu_id}),
            "CPUExecutionProvider",
        ],
    )
    model = Kokoro.from_session(sess, "/tmp/voices-v1.0.bin")
    print(f"  GPU {gpu_id} providers:", sess.get_providers())
    workers.append((gpu_id, model, threading.Lock()))

_rr = itertools.count()
_pick_mutex = threading.Lock()


def pick_worker():
    """Always grabs an idle GPU immediately for true parallel T4 x2 execution."""
    with _pick_mutex:
        for gpu_id, model, lock in workers:
            if not lock.locked():
                lock.acquire()
                return gpu_id, model, lock
        gpu_id, model, lock = workers[next(_rr) % len(workers)]
    lock.acquire()
    return gpu_id, model, lock


app = FastAPI(title="Novel Explainer Dual-GPU TTS")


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
    return {
        "status": "ok",
        "model": "kokoro-v1.0-onnx",
        "gpus": len(workers),
        "providers": {f"gpu_{gid}": m.sess.get_providers() for gid, m, _ in workers},
    }


@app.post("/v1/audio/speech")
def synthesize(req: SpeechRequest, authorization: Optional[str] = Header(default=None)):
    check_auth(authorization)
    text = req.input.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Empty input text")

    voice = "af_heart" if (not req.voice or req.voice == "af") else req.voice.strip()
    lang = "en-gb" if voice.startswith("b") else "en-us"
    speed = max(0.70, min(1.30, float(req.speed or 0.90)))

    gpu_id, model, lock = pick_worker()
    t0 = time.time()
    try:
        samples, sr = model.create(text, voice=voice, speed=speed, lang=lang)
    finally:
        lock.release()

    elapsed = time.time() - t0
    print(f"[GPU {gpu_id}] {len(text)} chars -> {elapsed:.2f}s (voice={voice}, speed={speed:.2f})")

    buf = io.BytesIO()
    sf.write(buf, samples, sr, format="WAV", subtype="PCM_16")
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
