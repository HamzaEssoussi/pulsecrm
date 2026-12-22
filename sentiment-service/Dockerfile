FROM python:3.12-slim
ENV PYTHONPATH=/srv \
    PYTHONUNBUFFERED=1 \
    BIND_HOST=0.0.0.0 \
    PORT=8001
WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir --retries 10 --timeout 120 -r requirements.txt
COPY app ./app
EXPOSE 8001
CMD ["sh", "-c", "exec python -m uvicorn app.main:app --app-dir /srv --host \"$BIND_HOST\" --port \"$PORT\""]
