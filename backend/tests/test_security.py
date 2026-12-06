import pytest
from fastapi import HTTPException

from app import security
from app.config import Settings
from app.security import require_api_key


def test_rejects_missing_key():
    with pytest.raises(HTTPException) as exc:
        require_api_key(None)
    assert exc.value.status_code == 401


def test_rejects_wrong_key():
    with pytest.raises(HTTPException) as exc:
        require_api_key("not-the-key")
    assert exc.value.status_code == 401


def test_production_rejects_default_server_key_before_authentication(monkeypatch):
    monkeypatch.setattr(security.settings, "app_env", "production")
    monkeypatch.setattr(security.settings, "api_key", "development-only-change-this-key")

    with pytest.raises(HTTPException) as exc:
        require_api_key("development-only-change-this-key")

    assert exc.value.status_code == 503
    assert exc.value.detail == "Server API key is not configured"


def test_production_accepts_a_configured_server_key(monkeypatch):
    monkeypatch.setattr(security.settings, "app_env", "production")
    monkeypatch.setattr(security.settings, "api_key", "a-strong-configured-key")

    assert require_api_key("a-strong-configured-key") is None


def test_environment_name_is_normalized_and_non_development_requires_key():
    production = Settings(app_env=" Production ")
    staging = Settings(app_env="staging")
    development = Settings(app_env=" DEVELOPMENT ")

    assert production.app_env == "production"
    assert production.requires_explicit_api_key
    assert staging.requires_explicit_api_key
    assert not development.requires_explicit_api_key


def test_blank_environment_name_is_rejected():
    with pytest.raises(ValueError):
        Settings(app_env="   ")


def test_non_ascii_wrong_key_is_rejected_without_comparison_error(monkeypatch):
    monkeypatch.setattr(security.settings, "app_env", "development")
    monkeypatch.setattr(security.settings, "api_key", "configured-ascii-key")

    with pytest.raises(HTTPException) as exc:
        require_api_key("错误的密钥")

    assert exc.value.status_code == 401
