from fastapi import HTTPException
from app.security import require_api_key

def test_rejects_missing_key():
    try:
        require_api_key(None)
        assert False, "Expected authentication failure"
    except HTTPException as exc:
        assert exc.status_code == 401

def test_rejects_wrong_key():
    try:
        require_api_key("not-the-key")
        assert False, "Expected authentication failure"
    except HTTPException as exc:
        assert exc.status_code == 401
