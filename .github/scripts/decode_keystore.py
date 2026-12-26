#!/usr/bin/env python3
"""
Safely decode and validate the Android signing keystore for GitHub Actions.

Priority:
1. If KEYSTORE_BASE64 and KEYSTORE_PASSWORD are set, sanitize and decode
   KEYSTORE_BASE64 to <runner_temp>/release.jks, verify it with keytool
   (handling PKCS12/JKS defaults, case-insensitive aliases, and trailing CRLF),
   and export resolved non-secret outputs (plus masked passwords via GITHUB_ENV).
2. Otherwise, if debug.keystore.base64 exists in the repository, decode and
   verify it for consistent signing.
3. Otherwise (when neither release secrets nor debug.keystore.base64 are
   present), reuse a cached CI keystore under <runner_temp>/sweep-ci-keystore
   or generate a fresh PKCS12 RSA-2048 keystore with a random password and
   signal the workflow to cache it so CI builds succeed immediately.
"""

from __future__ import annotations

import base64
import os
import re
import secrets
import shutil
import subprocess
import sys
from pathlib import Path
from urllib.parse import unquote

_ZERO_WIDTH_RE = re.compile(r"[\u200b-\u200f\u202a-\u202e\u2060\ufeff\ufffe]")
_ESCAPED_WS_RE = re.compile(r"\\[rnt]")
_ALL_WS_RE = re.compile(r"[\s\u00a0]+")
_BASE64_ALLOWED = set("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=")
_PRIVATE_KEY_ENTRY_RE = re.compile(
    r"^(.*?),\s*[A-Z][a-z]{2}\s+\d{1,2},\s+\d{4},\s*PrivateKeyEntry\b"
)


def write_output(key: str, value: str) -> None:
    gh_out = os.environ.get("GITHUB_OUTPUT")
    if gh_out:
        with open(gh_out, "a", encoding="utf-8") as fh:
            fh.write(f"{key}={value}\n")


def write_masked_env(key: str, value: str) -> None:
    # Always mask before writing sensitive values to GITHUB_ENV
    if value:
        for line in value.splitlines():
            if line:
                print(f"::add-mask::{line}", flush=True)
    gh_env = os.environ.get("GITHUB_ENV")
    if gh_env:
        delimiter = "__SWEEP_EOF__"
        while delimiter in value:
            delimiter += "_X"
        with open(gh_env, "a", encoding="utf-8") as fh:
            fh.write(f"{key}<<{delimiter}\n{value}\n{delimiter}\n")


def find_keytool() -> str:
    found = shutil.which("keytool")
    if found:
        return found
    java_home = os.environ.get("JAVA_HOME", "")
    if java_home:
        candidate = Path(java_home) / "bin" / "keytool"
        if candidate.is_file():
            return str(candidate)
    print("::error::keytool executable not found on PATH or in $JAVA_HOME/bin.")
    sys.exit(1)


def sanitize_and_decode_b64(raw_text: str, label: str) -> bytes:
    # Handle accidental UTF-16 null-byte padding (e.g., PowerShell '>' redirection)
    if "\x00" in raw_text:
        text = raw_text.replace("\x00", "")
    else:
        text = raw_text

    # Strip BOM and zero-width characters
    text = _ZERO_WIDTH_RE.sub("", text).strip()

    # Strip accidental Python bytes literal wrapper: b'...' or b"..."
    if len(text) >= 3 and text[0] in ("b", "B") and text[1] in ("'", '"') and text[-1] == text[1]:
        text = text[2:-1].strip()

    # Strip accidental surrounding quotes or backticks
    while len(text) >= 2 and text[0] == text[-1] and text[0] in ("'", '"', "`"):
        text = text[1:-1].strip()

    # Strip accidental data URI prefix
    if "," in text and text.lower().startswith("data:") and "base64" in text.split(",", 1)[0].lower():
        text = text.split(",", 1)[1].strip()

    # Strip PEM headers/footers (e.g., Windows certutil -encode output)
    lines = [ln for ln in text.splitlines() if not ln.strip().startswith("-----")]
    text = "".join(lines)

    # Convert literal escaped \r, \n, \t sequences left over from JSON/.env copy-paste
    text = _ESCAPED_WS_RE.sub("", text)

    # Decode URL-encoded base64 if percent-encoded (%2B, %2F, %3D, %0A, etc.)
    if "%" in text and re.search(r"%[0-9A-Fa-f]{2}", text):
        text = unquote(text)

    # Remove all whitespace (including NBSP) and convert URL-safe alphabet
    cleaned = _ALL_WS_RE.sub("", text).replace("-", "+").replace("_", "/")

    # Check for obvious non-base64 characters (report codepoints only, never secret text)
    invalid_chars = sorted({ch for ch in cleaned if ch not in _BASE64_ALLOWED})
    if invalid_chars:
        bad_desc = ", ".join(f"U+{ord(c):04X}" for c in invalid_chars[:8])
        print(
            f"::error::{label} contains invalid non-base64 characters "
            f"({len(invalid_chars)} unique: {bad_desc}). "
            "Re-encode with: base64 -w 0 release.jks (Linux) or "
            "base64 -i release.jks | tr -d '\\n' (macOS) or "
            "[Convert]::ToBase64String([IO.File]::ReadAllBytes('release.jks')) | Set-Clipboard (PowerShell)."
        )
        sys.exit(1)

    # Strip trailing '=' and re-pad accurately
    cleaned = cleaned.rstrip("=")
    if not cleaned:
        print(f"::error::{label} is empty after stripping whitespace.")
        sys.exit(1)

    if len(cleaned) % 4 == 1:
        print(
            f"::error::{label} has invalid base64 length ({len(cleaned)} after trimming padding). "
            "The secret appears truncated — re-encode and paste the entire string."
        )
        sys.exit(1)

    cleaned += "=" * ((-len(cleaned)) % 4)

    try:
        data = base64.b64decode(cleaned, validate=True)
    except Exception as exc:
        print(f"::error::Failed to decode {label} (cleaned length={len(cleaned)}): {exc}")
        sys.exit(1)

    if len(data) < 64:
        print(
            f"::error::Decoded {label} is suspiciously small ({len(data)} bytes); "
            "expected a JKS or PKCS12 keystore."
        )
        sys.exit(1)

    # Validate keystore header magic bytes:
    # JKS: 0xFEEDFEED, JCEKS: 0xCECECECE, PKCS12: ASN.1 SEQUENCE (0x30)
    magic4 = data[:4]
    if magic4 not in (b"\xfe\xed\xfe\xed", b"\xce\xce\xce\xce") and data[0] != 0x30:
        print(
            f"::error::Decoded {label} ({len(data)} bytes) does not start with a valid "
            "JKS, JCEKS, or PKCS12 header. Confirm you encoded the .jks/.keystore file itself."
        )
        sys.exit(1)

    return data


def _run_keytool(args: list[str], extra_env: dict[str, str]) -> subprocess.CompletedProcess[str]:
    env = os.environ.copy()
    env.update(extra_env)
    cmd = [find_keytool(), "-J-Duser.language=en", "-J-Duser.country=US", *args]
    return subprocess.run(cmd, capture_output=True, text=True, env=env)


def _list_keystore(path: Path, store_pass: str) -> subprocess.CompletedProcess[str]:
    return _run_keytool(
        ["-list", "-keystore", str(path), "-storepass:env", "SWEEP_STOREPASS"],
        {"SWEEP_STOREPASS": store_pass},
    )


def _parse_private_key_aliases(stdout: str) -> list[str]:
    aliases: list[str] = []
    for line in stdout.splitlines():
        m = _PRIVATE_KEY_ENTRY_RE.match(line.strip())
        if m:
            aliases.append(m.group(1).strip())
        elif "PrivateKeyEntry" in line and "," in line:
            aliases.append(line.split(",", 1)[0].strip())
    return aliases


def _detect_keystore_type(stdout: str) -> str:
    for line in stdout.splitlines():
        if line.lower().startswith("keystore type:"):
            return line.split(":", 1)[1].strip().upper()
    return ""


def verify_keystore(
    path: Path,
    store_pass: str,
    key_pass: str,
    key_alias: str | None,
) -> tuple[str, str, str]:
    """Return (resolved_alias, resolved_store_pass, resolved_key_pass)."""
    resolved_store_pass = store_pass
    proc = _list_keystore(path, resolved_store_pass)
    if proc.returncode != 0:
        trimmed_store = store_pass.strip("\r\n")
        if trimmed_store and trimmed_store != store_pass:
            retry = _list_keystore(path, trimmed_store)
            if retry.returncode == 0:
                print("::warning::KEYSTORE_PASSWORD had trailing CR/LF characters; trimmed automatically.")
                proc = retry
                resolved_store_pass = trimmed_store

    if proc.returncode != 0:
        err = (proc.stderr or proc.stdout).strip().replace("\n", " ")
        print(
            "::error::keytool failed to open decoded keystore "
            f"(wrong KEYSTORE_PASSWORD or corrupt keystore): {err}"
        )
        sys.exit(1)

    ks_type = _detect_keystore_type(proc.stdout)
    aliases = _parse_private_key_aliases(proc.stdout)
    print(f"Keystore type: {ks_type or 'unknown'}, private key entries: {len(aliases)}")

    if not aliases:
        print(
            "::error::Decoded keystore contains no PrivateKeyEntry entries "
            "(it may be a truststore or public certificate instead of a signing keystore)."
        )
        sys.exit(1)

    resolved_alias: str
    if key_alias:
        exact = next((a for a in aliases if a == key_alias), None)
        ci_match = next((a for a in aliases if a.lower() == key_alias.lower()), None)
        if exact is not None:
            resolved_alias = exact
        elif ci_match is not None:
            print(
                f"::warning::KEY_ALIAS '{key_alias}' matched stored alias '{ci_match}' "
                "(case-insensitive); using stored alias."
            )
            resolved_alias = ci_match
        elif len(aliases) == 1:
            print(
                f"::warning::KEY_ALIAS '{key_alias}' was not found, but keystore has only one "
                f"private key entry '{aliases[0]}'; using it automatically."
            )
            resolved_alias = aliases[0]
        else:
            print(
                f"::error::KEY_ALIAS '{key_alias}' not found in keystore. "
                f"Available private key aliases: {', '.join(aliases)}"
            )
            sys.exit(1)
    else:
        resolved_alias = aliases[0]
        print(f"Auto-detected key alias from keystore: {resolved_alias}")

    # Resolve & verify key password
    resolved_key_pass = key_pass if key_pass else resolved_store_pass
    if not key_pass:
        print("KEY_PASSWORD is not set; defaulting to KEYSTORE_PASSWORD.")

    if ks_type == "PKCS12" and resolved_key_pass != resolved_store_pass:
        # On JDK 9+, PKCS12 uses the store password to protect private keys.
        print(
            "::warning::PKCS12 keystore detected with KEY_PASSWORD != KEYSTORE_PASSWORD; "
            "using KEYSTORE_PASSWORD as key password."
        )
        resolved_key_pass = resolved_store_pass
    elif ks_type != "PKCS12":
        # Verify JKS/JCEKS private key password without modifying the keystore
        kp_proc = _run_keytool(
            [
                "-certreq",
                "-alias",
                resolved_alias,
                "-keystore",
                str(path),
                "-storepass:env",
                "SWEEP_STOREPASS",
                "-keypass:env",
                "SWEEP_KEYPASS",
            ],
            {"SWEEP_STOREPASS": resolved_store_pass, "SWEEP_KEYPASS": resolved_key_pass},
        )
        if kp_proc.returncode != 0:
            trimmed_kp = resolved_key_pass.strip("\r\n")
            if trimmed_kp and trimmed_kp != resolved_key_pass:
                retry_kp = _run_keytool(
                    [
                        "-certreq",
                        "-alias",
                        resolved_alias,
                        "-keystore",
                        str(path),
                        "-storepass:env",
                        "SWEEP_STOREPASS",
                        "-keypass:env",
                        "SWEEP_KEYPASS",
                    ],
                    {"SWEEP_STOREPASS": resolved_store_pass, "SWEEP_KEYPASS": trimmed_kp},
                )
                if retry_kp.returncode == 0:
                    print("::warning::KEY_PASSWORD had trailing CR/LF characters; trimmed automatically.")
                    kp_proc = retry_kp
                    resolved_key_pass = trimmed_kp
        if kp_proc.returncode != 0:
            err = (kp_proc.stderr or kp_proc.stdout).strip().replace("\n", " ")
            print(f"::error::KEY_PASSWORD failed to unlock alias '{resolved_alias}': {err}")
            sys.exit(1)

    return resolved_alias, resolved_store_pass, resolved_key_pass


def main() -> None:
    repo_root = Path(os.environ.get("GITHUB_WORKSPACE") or Path(__file__).resolve().parents[2])
    runner_temp = Path(os.environ.get("RUNNER_TEMP", ".")).resolve()
    runner_temp.mkdir(parents=True, exist_ok=True)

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

    if b64_secret.strip() and store_pass:
        out_path = runner_temp / "release.jks"
        data = sanitize_and_decode_b64(b64_secret, "KEYSTORE_BASE64")
        out_path.write_bytes(data)
        print(f"Decoded release keystore ({len(data)} bytes) to {out_path}")

        resolved_alias, resolved_store_pass, resolved_key_pass = verify_keystore(
            out_path, store_pass, key_pass, key_alias or None
        )
        print(f"Verified keystore integrity with keytool (alias={resolved_alias}).")

        write_masked_env("RESOLVED_KEYSTORE_PASSWORD", resolved_store_pass)
        write_masked_env("RESOLVED_KEY_PASSWORD", resolved_key_pass)
        write_output("keystore_path", str(out_path))
        write_output("key_alias", resolved_alias)
        write_output("use_fallback", "false")
        write_output("save_ci_cache", "false")
        return

    # Fallback 2: repository's committed debug.keystore.base64
    if b64_secret.strip():
        print(
            "::warning::KEYSTORE_BASE64 is set, but KEYSTORE_PASSWORD is missing. "
            "Attempting fallback signing keystore so the build still completes."
        )
    else:
        print(
            "::warning::Release keystore secrets are not configured yet. "
            "Attempting fallback signing keystore."
        )

    fallback_src = repo_root / "debug.keystore.base64"
    if fallback_src.is_file():
        fallback_out = repo_root / "debug.keystore"
        data = sanitize_and_decode_b64(
            fallback_src.read_text(encoding="utf-8", errors="replace"),
            "debug.keystore.base64",
        )
        fallback_out.write_bytes(data)
        verify_keystore(fallback_out, "android", "android", "androiddebugkey")
        print(f"Decoded and verified fallback debug.keystore ({len(data)} bytes).")

        write_output("keystore_path", "")
        write_output("key_alias", "androiddebugkey")
        write_output("use_fallback", "true")
        write_output("save_ci_cache", "false")
        return

    # Fallback 3: cached or freshly generated CI keystore under RUNNER_TEMP
    ci_dir = runner_temp / "sweep-ci-keystore"
    ci_ks = ci_dir / "ci-release.jks"
    ci_pw_file = ci_dir / "ci-release.pass"
    ci_alias = "sweep_ci"
    save_cache = False

    if ci_ks.is_file() and ci_pw_file.is_file():
        ci_pass = ci_pw_file.read_text(encoding="utf-8").strip("\r\n")
        resolved_alias, resolved_store_pass, resolved_key_pass = verify_keystore(
            ci_ks, ci_pass, ci_pass, ci_alias
        )
        print(
            "::warning::Neither release secrets nor debug.keystore.base64 were found. "
            "Reused cached CI signing keystore. Configure KEYSTORE_BASE64, KEYSTORE_PASSWORD, "
            "KEY_ALIAS, and KEY_PASSWORD secrets for permanent signing across cache expirations."
        )
        summary_note = (
            "### Signing Notice\n"
            "Reused a **cached temporary CI keystore** because neither GitHub Secrets "
            "(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`) nor `debug.keystore.base64` were found.\n"
            "Add those repository secrets for permanent signing that survives cache expiration.\n"
        )
    else:
        ci_dir.mkdir(parents=True, exist_ok=True)
        ci_pass = secrets.token_urlsafe(24)
        print(f"::add-mask::{ci_pass}", flush=True)
        gen = _run_keytool(
            [
                "-genkeypair",
                "-storetype",
                "PKCS12",
                "-keystore",
                str(ci_ks),
                "-storepass:env",
                "SWEEP_STOREPASS",
                "-alias",
                ci_alias,
                "-keypass:env",
                "SWEEP_KEYPASS",
                "-keyalg",
                "RSA",
                "-keysize",
                "2048",
                "-validity",
                "10000",
                "-dname",
                "CN=Sweep CI,O=Sweep,C=US",
            ],
            {"SWEEP_STOREPASS": ci_pass, "SWEEP_KEYPASS": ci_pass},
        )
        if gen.returncode != 0:
            err = (gen.stderr or gen.stdout).strip().replace("\n", " ")
            print(f"::error::Failed to generate fallback CI keystore: {err}")
            sys.exit(1)

        ci_pw_file.write_text(ci_pass, encoding="utf-8")
        try:
            os.chmod(ci_pw_file, 0o600)
            os.chmod(ci_ks, 0o600)
        except OSError:
            pass

        resolved_alias, resolved_store_pass, resolved_key_pass = verify_keystore(
            ci_ks, ci_pass, ci_pass, ci_alias
        )
        save_cache = True
        print(
            "::warning::Neither release secrets nor debug.keystore.base64 were found. "
            "Generated a new temporary CI signing keystore and scheduled it to be cached. "
            "Add KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD secrets for permanent signing."
        )
        summary_note = (
            "### Signing Notice\n"
            "Generated and cached a **temporary CI keystore** because neither GitHub Secrets "
            "(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`) nor `debug.keystore.base64` were found.\n"
            "GitHub Actions caches expire after 7 days of inactivity—configure repository secrets "
            "(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) so future updates "
            "always install cleanly over existing builds.\n"
        )

    gh_summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if gh_summary:
        with open(gh_summary, "a", encoding="utf-8") as fh:
            fh.write(summary_note)

    write_masked_env("RESOLVED_KEYSTORE_PASSWORD", resolved_store_pass)
    write_masked_env("RESOLVED_KEY_PASSWORD", resolved_key_pass)
    write_output("keystore_path", str(ci_ks))
    write_output("key_alias", resolved_alias)
    write_output("use_fallback", "false")
    write_output("save_ci_cache", "true" if save_cache else "false")


if __name__ == "__main__":
    main()
