#!/usr/bin/env python3
"""
Safely decode and validate the Android signing keystore for GitHub Actions.

Priority:
1. If KEYSTORE_BASE64, KEYSTORE_PASSWORD, and KEY_PASSWORD are all set, sanitize
   and decode KEYSTORE_BASE64 to <runner_temp>/release.jks and verify it with keytool.
2. Otherwise fall back to the repository's committed debug.keystore.base64 so CI
   builds stay consistently signed instead of failing when secrets aren't set yet.
"""

from __future__ import annotations

import base64
import os
import re
import subprocess
import sys
from pathlib import Path


def write_output(key: str, value: str) -> None:
    gh_out = os.environ.get("GITHUB_OUTPUT")
    if gh_out:
        with open(gh_out, "a", encoding="utf-8") as fh:
            fh.write(f"{key}={value}\n")


def sanitize_and_decode_b64(raw_text: str, label: str) -> bytes:
    text = raw_text.lstrip("\ufeff").strip()

    # Strip accidental surrounding quotes
    if len(text) >= 2 and text[0] == text[-1] and text[0] in ("'", '"'):
        text = text[1:-1].strip()

    # Strip accidental data URI prefix
    if "," in text and text.lower().startswith("data:") and "base64" in text.split(",", 1)[0].lower():
        text = text.split(",", 1)[1].strip()

    # Strip PEM headers/footers if user wrapped output
    lines = [ln for ln in text.splitlines() if not ln.strip().startswith("-----")]
    text = "".join(lines)

    # Remove all whitespace and convert URL-safe alphabet
    cleaned = re.sub(r"\s+", "", text).replace("-", "+").replace("_", "/")

    # Check for obvious non-base64 characters (report count & sample classes only, never secret text)
    invalid_chars = sorted({ch for ch in cleaned if ch not in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="})
    if invalid_chars:
        bad_desc = ", ".join(repr(c) for c in invalid_chars[:8])
        print(
            f"::error::{label} contains invalid non-base64 characters ({len(invalid_chars)} unique: {bad_desc}). "
            "Re-encode with: base64 -w 0 release.jks (Linux) or base64 -i release.jks | tr -d '\\n' (macOS). "
            "On PowerShell, do NOT use '>' (it writes UTF-16); use [Convert]::ToBase64String([IO.File]::ReadAllBytes('release.jks')) | Set-Clipboard."
        )
        sys.exit(1)

    # Strip trailing '=' and re-pad accurately
    cleaned = cleaned.rstrip("=")
    if not cleaned:
        print(f"::error::{label} is empty after stripping whitespace.")
        sys.exit(1)

    padding = (-len(cleaned)) % 4
    cleaned += "=" * padding

    try:
        data = base64.b64decode(cleaned, validate=True)
    except Exception as exc:
        print(f"::error::Failed to decode {label} (cleaned length={len(cleaned)}): {exc}")
        sys.exit(1)

    if len(data) < 64:
        print(f"::error::Decoded {label} is suspiciously small ({len(data)} bytes); expected a JKS/PKCS12 keystore.")
        sys.exit(1)

    return data


def verify_keystore(path: Path, store_pass: str, key_alias: str | None) -> str:
    cmd = ["keytool", "-list", "-keystore", str(path), "-storepass", store_pass]
    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        err = (proc.stderr or proc.stdout).strip().replace("\n", " ")
        print(f"::error::keytool failed to open decoded keystore (wrong KEYSTORE_PASSWORD or corrupt file): {err}")
        sys.exit(1)

    aliases = [
        line.split(",", 1)[0].strip()
        for line in proc.stdout.splitlines()
        if "PrivateKeyEntry" in line and "," in line
    ]
    if key_alias:
        if aliases and key_alias not in aliases:
            print(
                f"::error::KEY_ALIAS '{key_alias}' not found in keystore. "
                f"Available private key aliases: {', '.join(aliases)}"
            )
            sys.exit(1)
        return key_alias

    if aliases:
        print(f"Auto-detected key alias from keystore: {aliases[0]}")
        return aliases[0]

    return "upload"


def main() -> None:
    runner_temp = Path(os.environ.get("RUNNER_TEMP", "."))
    b64_secret = os.environ.get("KEYSTORE_BASE64", "")
    store_pass = os.environ.get("KEYSTORE_PASSWORD", "")
    key_pass = os.environ.get("KEY_PASSWORD", "")
    key_alias = os.environ.get("KEY_ALIAS", "").strip()

    print(
        "Secret status -> "
        f"KEYSTORE_BASE64: {'set' if b64_secret.strip() else 'missing'} (len={len(b64_secret.strip())}), "
        f"KEYSTORE_PASSWORD: {'set' if store_pass else 'missing'}, "
        f"KEY_ALIAS: {'set' if key_alias else 'missing'}, "
        f"KEY_PASSWORD: {'set' if key_pass else 'missing'}"
    )

    if b64_secret.strip() and store_pass and key_pass:
        out_path = runner_temp / "release.jks"
        data = sanitize_and_decode_b64(b64_secret, "KEYSTORE_BASE64")
        out_path.write_bytes(data)
        print(f"Decoded release keystore ({len(data)} bytes) to {out_path}")

        resolved_alias = verify_keystore(out_path, store_pass, key_alias or None)
        print(f"Verified keystore integrity with keytool (alias={resolved_alias}).")

        write_output("keystore_path", str(out_path))
        write_output("key_alias", resolved_alias)
        write_output("use_fallback", "false")
        return

    # Fallback: use repository's committed debug.keystore.base64
    if b64_secret.strip():
        print(
            "::warning::KEYSTORE_BASE64 is set, but KEYSTORE_PASSWORD or KEY_PASSWORD is missing. "
            "Falling back to repository debug.keystore.base64 so the build still completes with a consistent signature."
        )
    else:
        print(
            "::warning::Release keystore secrets are not configured yet. "
            "Falling back to repository debug.keystore.base64 for consistent signing."
        )

    fallback_src = Path("debug.keystore.base64")
    if not fallback_src.is_file():
        print("::error::Neither complete release secrets nor debug.keystore.base64 file is available.")
        sys.exit(1)

    fallback_out = Path("debug.keystore")
    data = sanitize_and_decode_b64(fallback_src.read_text(encoding="utf-8"), "debug.keystore.base64")
    fallback_out.write_bytes(data)
    verify_keystore(fallback_out, "android", "androiddebugkey")
    print(f"Decoded and verified fallback debug.keystore ({len(data)} bytes).")

    write_output("keystore_path", "")
    write_output("key_alias", "androiddebugkey")
    write_output("use_fallback", "true")


if __name__ == "__main__":
    main()
