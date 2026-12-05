"""Stores one API key per client instance ("profile") on the local machine.

Each profile is a separate client instance: it registers once through
POST /v1/clients and keeps its own API key, so the service can tell
instances apart by the key they send.

Authors: Emily Wang, Claude Code
"""

from __future__ import annotations

import json
import os
import re
from dataclasses import dataclass
from pathlib import Path

_PROFILE_NAME = re.compile(r"^[A-Za-z0-9_-]{1,64}$")


@dataclass
class Profile:
    """One client instance: where it connects and which key it uses."""

    name: str
    base_url: str
    client_id: int | None = None
    api_key: str | None = None


def config_dir() -> Path:
    """Returns the directory that holds profile files.

    NAISA_CLIENT_HOME overrides the default, which is ~/.naisa-client.
    """
    override = os.environ.get("NAISA_CLIENT_HOME")
    return Path(override) if override else Path.home() / ".naisa-client"


def profile_path(name: str) -> Path:
    """Returns the file for a profile, rejecting unsafe names."""
    if not _PROFILE_NAME.match(name):
        raise ValueError("Profile names may only use letters, digits, '-' and '_'.")
    return config_dir() / f"{name}.json"


def load_profile(name: str, base_url: str) -> Profile:
    """Loads a saved profile, or returns an unregistered one.

    A key issued by one service is not reused for a different base URL.
    """
    path = profile_path(name)
    if path.exists():
        saved = json.loads(path.read_text(encoding="utf-8"))
        if saved.get("base_url") == base_url:
            return Profile(name, base_url, saved.get("client_id"), saved.get("api_key"))
    return Profile(name, base_url)


def save_profile(profile: Profile) -> Path:
    """Writes a profile file readable only by the current user."""
    path = profile_path(profile.name)
    path.parent.mkdir(parents=True, exist_ok=True)
    data = {
        "base_url": profile.base_url,
        "client_id": profile.client_id,
        "api_key": profile.api_key,
    }
    path.write_text(json.dumps(data, indent=2), encoding="utf-8")
    try:
        path.chmod(0o600)
    except OSError:
        pass
    return path
