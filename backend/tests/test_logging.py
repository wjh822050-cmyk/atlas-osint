import json
import logging

from app.config import Settings
from app.logging_config import JsonLogFormatter


def test_json_log_formatter_includes_only_approved_structured_fields():
    test_settings = Settings(
        app_env="testing",
        api_key="test-fixture-api-key",
    )
    record = logging.LogRecord(
        name="atlas.api",
        level=logging.INFO,
        pathname=__file__,
        lineno=1,
        msg="http_request",
        args=(),
        exc_info=None,
    )
    record.request_id = "request-123"
    record.method = "GET"
    record.path = "/health/ready"
    record.status_code = 200
    record.duration_ms = 1.25
    record.api_key = test_settings.api_key

    formatted = JsonLogFormatter().format(record)
    payload = json.loads(formatted)

    assert payload["event"] == "http_request"
    assert payload["request_id"] == "request-123"
    assert payload["status_code"] == 200
    assert "api_key" not in payload
    assert test_settings.api_key not in formatted
