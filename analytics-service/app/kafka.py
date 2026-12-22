import json
import logging
import threading
import time
from collections.abc import Callable
from typing import Any

from confluent_kafka import Consumer, KafkaError, KafkaException, TopicPartition

logger = logging.getLogger(__name__)


class EventConsumer:
    def __init__(
        self,
        bootstrap_servers: str,
        topics: list[str],
        group_id: str,
        handler: Callable[[dict[str, Any]], None],
    ) -> None:
        self._bootstrap_servers = bootstrap_servers
        self._topics = topics
        self._group_id = group_id
        self._handler = handler
        self._stopping = threading.Event()
        self._thread = threading.Thread(target=self._run, name=f"kafka-{group_id}", daemon=True)

    def start(self) -> None:
        self._thread.start()

    def stop(self) -> None:
        self._stopping.set()
        self._thread.join(timeout=10)
        if self._thread.is_alive():
            raise TimeoutError(f"Kafka consumer thread {self._group_id} did not stop within 10 seconds")

    def _run(self) -> None:
        consumer = Consumer({
            "bootstrap.servers": self._bootstrap_servers,
            "group.id": self._group_id,
            "enable.auto.commit": False,
            "auto.offset.reset": "earliest",
        })
        consumer.subscribe(self._topics)
        try:
            while not self._stopping.is_set():
                message = consumer.poll(1)
                if message is None:
                    continue
                if message.error():
                    if message.error().code() != KafkaError._PARTITION_EOF:
                        logger.error("Kafka consumer %s received an error: %s", self._group_id, message.error())
                    continue
                try:
                    self._handler(json.loads(message.value()))
                    consumer.commit(message=message, asynchronous=False)
                except Exception:
                    logger.exception("Kafka event processing failed in consumer %s", self._group_id)
                    try:
                        consumer.seek(TopicPartition(message.topic(), message.partition(), message.offset()))
                    except KafkaException:
                        logger.exception("Could not seek to failed Kafka message for %s", self._group_id)
                    time.sleep(1)
        finally:
            consumer.close()
