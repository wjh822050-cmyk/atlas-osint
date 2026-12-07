import hashlib
import os
from pathlib import Path
import subprocess

import pytest


BACKEND_DIR = Path(__file__).resolve().parents[1]
BACKUP_SCRIPT = BACKEND_DIR / "scripts" / "backup-postgres.sh"
RESTORE_SCRIPT = BACKEND_DIR / "scripts" / "restore-postgres.sh"

FAKE_DOCKER = r"""#!/bin/sh
printf '%s\n' "$*" >> "$DOCKER_LOG"
case "$MOCK_DOCKER_MODE" in
  backup-fail) exit 17 ;;
  backup-empty) exit 0 ;;
  backup-success)
    printf 'fake-postgres-custom-archive\n'
    exit 0
    ;;
  restore-list-fail)
    case "$*" in *"--list"*) exit 19 ;; esac
    exit 0
    ;;
  restore-success) exit 0 ;;
  *) echo "unexpected mock mode" >&2; exit 90 ;;
esac
"""


@pytest.fixture
def sandbox(tmp_path):
    bin_dir = tmp_path / "bin"
    bin_dir.mkdir()
    docker = bin_dir / "docker"
    docker.write_text(FAKE_DOCKER, encoding="utf-8")
    docker.chmod(0o755)

    backup_dir = tmp_path / "backups"
    log_path = tmp_path / "docker.log"
    env = os.environ.copy()
    env.update(
        {
            "PATH": f"{bin_dir}{os.pathsep}{env.get('PATH', '')}",
            "BACKUP_DIR": str(backup_dir),
            "DOCKER_LOG": str(log_path),
        }
    )
    return backup_dir, log_path, env


def run_script(script, env, *args, mode=None, confirm=None):
    process_env = env.copy()
    if mode is not None:
        process_env["MOCK_DOCKER_MODE"] = mode
    if confirm is not None:
        process_env["CONFIRM_RESTORE"] = confirm
    else:
        process_env.pop("CONFIRM_RESTORE", None)
    return subprocess.run(
        ["bash", str(script), *map(str, args)],
        cwd=BACKEND_DIR,
        env=process_env,
        text=True,
        capture_output=True,
        check=False,
    )


def create_backup(backup_dir, name="fixture.dump", payload=b"valid test archive"):
    backup_dir.mkdir(parents=True, exist_ok=True)
    backup = backup_dir / name
    backup.write_bytes(payload)
    digest = hashlib.sha256(payload).hexdigest()
    (backup_dir / f"{name}.sha256").write_text(
        f"{digest}  {name}\n", encoding="utf-8"
    )
    return backup


def docker_calls(log_path):
    return log_path.read_text(encoding="utf-8").splitlines() if log_path.exists() else []


def test_backup_publishes_nonempty_dump_and_checksum(sandbox):
    backup_dir, log_path, env = sandbox

    result = run_script(BACKUP_SCRIPT, env, mode="backup-success")

    assert result.returncode == 0, result.stderr
    backups = list(backup_dir.glob("*.dump"))
    assert len(backups) == 1
    backup = backups[0]
    assert backup.read_bytes() == b"fake-postgres-custom-archive\n"
    checksum = Path(f"{backup}.sha256")
    assert checksum.is_file()
    assert "  " + backup.name in checksum.read_text(encoding="utf-8")
    assert not Path(f"{backup}.tmp").exists()
    assert docker_calls(log_path)
    assert "pg_dump --format=custom" in docker_calls(log_path)[0]


@pytest.mark.parametrize("mode", ["backup-fail", "backup-empty"])
def test_backup_failure_or_empty_dump_is_not_published(sandbox, mode):
    backup_dir, _log_path, env = sandbox

    result = run_script(BACKUP_SCRIPT, env, mode=mode)

    assert result.returncode != 0
    assert list(backup_dir.glob("*.dump")) == []
    assert list(backup_dir.glob("*.tmp")) == []


def test_restore_requires_explicit_confirmation_before_docker(sandbox):
    backup_dir, log_path, env = sandbox
    backup = create_backup(backup_dir)

    result = run_script(RESTORE_SCRIPT, env, backup)

    assert result.returncode == 2
    assert "CONFIRM_RESTORE=YES" in result.stderr
    assert docker_calls(log_path) == []


def test_restore_rejects_missing_checksum_before_docker(sandbox):
    backup_dir, log_path, env = sandbox
    backup_dir.mkdir(parents=True)
    backup = backup_dir / "missing-checksum.dump"
    backup.write_bytes(b"archive")

    result = run_script(RESTORE_SCRIPT, env, backup, mode="restore-success", confirm="YES")

    assert result.returncode != 0
    assert "missing" in result.stderr.lower()
    assert docker_calls(log_path) == []


def test_restore_rejects_checksum_mismatch_before_docker(sandbox):
    backup_dir, log_path, env = sandbox
    backup = create_backup(backup_dir, payload=b"original")
    backup.write_bytes(b"tampered")

    result = run_script(RESTORE_SCRIPT, env, backup, mode="restore-success", confirm="YES")

    assert result.returncode != 0
    assert docker_calls(log_path) == []


def test_restore_rejects_invalid_archive_before_running_restore(sandbox):
    backup_dir, log_path, env = sandbox
    backup = create_backup(backup_dir)

    result = run_script(RESTORE_SCRIPT, env, backup, mode="restore-list-fail", confirm="YES")

    assert result.returncode != 0
    calls = docker_calls(log_path)
    assert len(calls) == 1
    assert "--list" in calls[0]
    assert "--clean" not in calls[0]


def test_restore_runs_transactional_restore_after_validation(sandbox):
    backup_dir, log_path, env = sandbox
    backup = create_backup(backup_dir)

    result = run_script(RESTORE_SCRIPT, env, backup, mode="restore-success", confirm="YES")

    assert result.returncode == 0, result.stderr
    calls = docker_calls(log_path)
    assert len(calls) == 2
    assert "--list" in calls[0]
    assert "--single-transaction" in calls[1]
    assert "--exit-on-error" in calls[1]
