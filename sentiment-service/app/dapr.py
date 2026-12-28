import json
import os
from typing import Any
from urllib.error import URLError
from urllib.parse import quote, urlencode
from urllib.request import Request, urlopen


class DaprPublisher:
    def publish(self, topic: str, key: str, event: dict[str, Any]) -> None:
        port = os.getenv("DAPR_HTTP_PORT", "3500")
        query = urlencode({"metadata.partitionKey": key})
        request = Request(
            f"http://127.0.0.1:{port}/v1.0/publish/pubsub/{quote(topic, safe='')}?{query}",
            data=json.dumps(event, ensure_ascii=False).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with urlopen(request, timeout=10) as response:
                if response.status < 200 or response.status >= 300:
                    raise RuntimeError(f"Dapr publish to {topic} returned HTTP {response.status}")
        except URLError as error:
            raise RuntimeError(f"Dapr publish to {topic} failed") from error
