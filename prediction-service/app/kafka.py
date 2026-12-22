import json
import logging
import threading
from collections.abc import Callable
from typing import Any

from confluent_kafka import Consumer, KafkaError, KafkaException, Producer, TopicPartition

logger = logging.getLogger(__name__)


class EventProducer:
    def __init__(self, bootstrap_servers: str) -> None:
        self._producer = Producer({
            "bootstrap.servers": bootstrap_servers,
            "enable.idempotence": True,
            "acks": "all",
        })

    def publish(self, topic: str, key: str, event: dict[str, Any]) -> None:
        delivery_errors: list[KafkaError] = []

        def delivered(error: KafkaError | None, _message: Any) -> None:
            if error is not None:
                delivery_errors.append(error)

        self._producer.produce(
            topic, key=key, value=json.dumps(event, ensure_ascii=False), on_delivery=delivered
        )
        remaining = self._producer.flush(10)
        if remaining:
            raise TimeoutError(f"Kafka did not deliver event to {topic} within 10 seconds")
        if delivery_errors:
            raise KafkaException(delivery_errors[0])

    def close(self) -> None:
        if self._producer.flush(10):
            raise TimeoutError("Kafka producer did not flush within 10 seconds")


class EventConsumer:
    def __init__(
        self,
        bootstrap_servers: str,
        topic: str,
        group_id: str,
        handler: Callable[[dict[str, Any]], None],
    ) -> None:
        self._bootstrap_servers = bootstrap_servers
        self._topic = topic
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
        consumer.subscribe([self._topic])
        retry_delay_seconds = 1.0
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
                    retry_delay_seconds = 1.0
                except Exception as error:
                    logger.exception("Kafka event processing failed in consumer %s", self._group_id)
                    try:
                        consumer.seek(TopicPartition(message.topic(), message.partition(), message.offset()))
                    except KafkaException:
                        logger.exception("Could not seek to failed Kafka message for %s", self._group_id)
                    retry_after_seconds = getattr(error, "retry_after_seconds", None)
                    if retry_after_seconds is not None:
                        delay_seconds = max(1.0, retry_after_seconds)
                        retry_delay_seconds = 1.0
                    else:
                        delay_seconds = retry_delay_seconds
                        retry_delay_seconds = min(retry_delay_seconds * 2, 60.0)
                    logger.warning(
                        "Retrying Kafka event in %.1f seconds for consumer %s",
                        delay_seconds,
                        self._group_id,
                    )
                    self._stopping.wait(delay_seconds)
        finally:
            consumer.close()
