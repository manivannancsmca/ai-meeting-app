# The models that tell voices apart: pyannote segmentation 3.0 (MIT) and 3D-Speaker CAM++ (Apache 2.0), about 35 MB.
# They are part of the image, so the service needs no account and no internet for them.
FROM python:3.13-slim AS speaker-models
WORKDIR /models
ADD --checksum=sha256:24615ee884c897d9d2ba09bb4d30da6bb1b15e685065962db5b02e76e4996488 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-segmentation-models/sherpa-onnx-pyannote-segmentation-3-0.tar.bz2 turns.tar.bz2
# "recongition" is the spelling of the publisher
ADD --chmod=644 --checksum=sha256:98daf9bcf1c8abf3db374fec4c27a5eda7c58705bb3f180d057b085a72a88bb5 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx voice.onnx
RUN python -c "import tarfile; t = tarfile.open('turns.tar.bz2'); open('turns.onnx', 'wb').write(t.extractfile('sherpa-onnx-pyannote-segmentation-3-0/model.onnx').read())" \
  && rm turns.tar.bz2

FROM python:3.13-slim AS base
WORKDIR /app
# The ONNX library would otherwise report its use to Microsoft.
ENV ORT_DISABLE_TELEMETRY=1
COPY requirements*.txt ./
RUN --mount=type=cache,target=/root/.cache/pip pip install -r requirements.txt
COPY --from=speaker-models /models /speaker-models
COPY *.py ./

# docker build --target test speech
FROM base AS test
RUN --mount=type=cache,target=/root/.cache/pip pip install -r requirements-test.txt
COPY tests tests
RUN python -m pytest -q tests

FROM base
RUN useradd --system app && mkdir /models && chown app /models
ENV HF_HOME=/models PYTHONUNBUFFERED=1
USER app
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8095"]
