#!/usr/bin/env python3
"""Publish built LibreHaptics for Minecraft JARs to Modrinth via API v2."""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from typing import Any

API_BASE = "https://api.modrinth.com/v2"
FABRIC_API_PROJECT_ID = "P7dR8mSH"
VIVECRAFT_PROJECT_ID = "wGoQDPN5"


def read_gradle_properties(path: str) -> dict[str, str]:
    props: dict[str, str] = {}
    with open(path, "r", encoding="utf-8") as f:
        for raw_line in f:
            line = raw_line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    return props


def infer_version_type(mod_version: str) -> str:
    lower = mod_version.lower()
    if "alpha" in lower:
        return "alpha"
    if "beta" in lower or "rc" in lower:
        return "beta"
    return "release"


def build_changelog(mod_version: str, changelog_file: str = "") -> str:
    repo = os.environ.get("GITHUB_REPOSITORY", "LibreHaptics/mod-Minecraft")
    release_url = f"https://github.com/{repo}/releases/tag/v{mod_version}"

    if changelog_file and os.path.isfile(changelog_file):
        with open(changelog_file, "r", encoding="utf-8") as cf:
            custom_text = cf.read().strip()
        if custom_text:
            if release_url in custom_text:
                return custom_text
            return f"Full release notes and checksums: {release_url}\n\n{custom_text}"

    lines = [f"Full release notes and checksums: {release_url}"]

    try:
        tags_raw = subprocess.check_output(
            ["git", "tag", "--sort=-v:refname"],
            stderr=subprocess.DEVNULL,
            text=True,
        ).splitlines()
        current_tag = f"v{mod_version}"
        prev_tag = None
        for tag in tags_raw:
            if tag == current_tag:
                continue
            if tag.startswith("v"):
                prev_tag = tag
                break

        log_range = f"{prev_tag}..HEAD" if prev_tag else "HEAD~10..HEAD"
        commits = subprocess.check_output(
            ["git", "log", log_range, "--no-merges", "--pretty=format:- %s"],
            stderr=subprocess.DEVNULL,
            text=True,
        ).splitlines()
        commits = [c for c in commits if c.strip()][:20]
        if commits:
            lines.append("")
            lines.append("### Changes")
            lines.extend(commits)
    except Exception:
        pass

    return "\n".join(lines)


def build_multipart_body(
    metadata: dict[str, Any],
    file_field: str,
    filename: str,
    file_bytes: bytes,
) -> tuple[bytes, str]:
    boundary = f"----LibreHapticsBoundary{uuid.uuid4().hex}"
    crlf = b"\r\n"
    chunks: list[bytes] = []

    meta_bytes = json.dumps(metadata, ensure_ascii=False).encode("utf-8")
    chunks.extend(
        [
            f"--{boundary}".encode("ascii"),
            crlf,
            b'Content-Disposition: form-data; name="data"',
            crlf,
            b"Content-Type: application/json; charset=utf-8",
            crlf,
            crlf,
            meta_bytes,
            crlf,
        ]
    )

    chunks.extend(
        [
            f"--{boundary}".encode("ascii"),
            crlf,
            f'Content-Disposition: form-data; name="{file_field}"; filename="{filename}"'.encode(
                "utf-8"
            ),
            crlf,
            b"Content-Type: application/java-archive",
            crlf,
            crlf,
            file_bytes,
            crlf,
            f"--{boundary}--".encode("ascii"),
            crlf,
        ]
    )

    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


def api_request(
    method: str,
    path: str,
    token: str,
    user_agent: str,
    body: bytes | None = None,
    content_type: str | None = None,
    max_attempts: int = 3,
) -> tuple[int, str]:
    url = f"{API_BASE}{path}"
    headers = {
        "Authorization": token,
        "User-Agent": user_agent,
        "Accept": "application/json",
    }
    if content_type:
        headers["Content-Type"] = content_type

    for attempt in range(1, max_attempts + 1):
        req = urllib.request.Request(url, data=body, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                return resp.status, resp.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as err:
            err_body = err.read().decode("utf-8", errors="replace")
            if err.code in (429, 500, 502, 503, 504) and attempt < max_attempts:
                retry_after = err.headers.get("Retry-After") or err.headers.get(
                    "X-Ratelimit-Reset"
                )
                wait_s = 10 * attempt
                if retry_after and retry_after.isdigit():
                    wait_s = max(1, min(60, int(retry_after)))
                print(
                    f"[WARN] HTTP {err.code} on {method} {path}; retrying in {wait_s}s...",
                    file=sys.stderr,
                )
                time.sleep(wait_s)
                continue
            return err.code, err_body
    raise RuntimeError(f"Exhausted retries for {method} {path}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Publish mod JARs to Modrinth")
    parser.add_argument("--project", default="librehaptics", help="Modrinth project slug or ID")
    parser.add_argument("--dist-dir", default="dist", help="Directory containing built JARs")
    parser.add_argument("--versions-file", default="versions.json", help="Path to versions.json")
    parser.add_argument("--props-file", default="gradle.properties", help="Path to gradle.properties")
    parser.add_argument("--readme-file", default="README.md", help="Path to README.md for body sync")
    parser.add_argument("--no-sync-readme", action="store_true", help="Skip syncing README.md to project body")
    parser.add_argument("--changelog-file", default="", help="Optional path to a pre-generated Markdown changelog file")
    parser.add_argument("--dry-run", action="store_true", help="Validate and print payloads without uploading")
    args = parser.parse_args()

    props = read_gradle_properties(args.props_file)
    mod_version = props["mod_version"]
    base_name = props["archives_base_name"]
    version_type = infer_version_type(mod_version)
    user_agent = f"LibreHaptics/mod-Minecraft/{mod_version} (https://github.com/LibreHaptics/mod-Minecraft)"

    with open(args.versions_file, "r", encoding="utf-8") as f:
        mc_entries = json.load(f)["versions"]

    changelog = build_changelog(mod_version, args.changelog_file)

    # Verify all JARs exist before touching the network.
    uploads: list[tuple[str, list[str], str, str, str]] = []
    for entry in mc_entries:
        mc = entry["mc"]
        game_versions = entry.get("modrinthGameVersions") or [mc]
        version_number = f"{mod_version}+mc{mc}"
        jar_name = f"{base_name}-{version_number}.jar"
        jar_path = os.path.join(args.dist_dir, jar_name)
        if not os.path.isfile(jar_path):
            print(f"[ERROR] Missing JAR: {jar_path}", file=sys.stderr)
            return 1
        uploads.append((mc, game_versions, version_number, jar_name, jar_path))

    if args.dry_run:
        print(f"[DRY-RUN] Project slug/ID : {args.project}")
        print(f"[DRY-RUN] Mod version     : {mod_version} ({version_type})")
        print(f"[DRY-RUN] JAR count       : {len(uploads)}")
        for mc, game_versions, version_number, jar_name, jar_path in uploads:
            size_kb = os.path.getsize(jar_path) / 1024.0
            print(f"  - {version_number} | MC {','.join(game_versions)} | {jar_name} ({size_kb:.1f} KiB)")
        print("[DRY-RUN] Changelog preview:")
        print(changelog)
        return 0

    token = os.environ.get("MODRINTH_TOKEN", "").strip()
    if not token:
        print("[ERROR] MODRINTH_TOKEN environment variable is empty.", file=sys.stderr)
        return 1

    status, body = api_request("GET", f"/project/{args.project}", token, user_agent)
    if status != 200:
        print(
            f"[ERROR] Failed to fetch Modrinth project '{args.project}' (HTTP {status}): {body}",
            file=sys.stderr,
        )
        return 1
    project = json.loads(body)
    project_id = project["id"]
    project_slug = project.get("slug", args.project)
    print(
        f"Resolved Modrinth project: {project_slug} (id={project_id}, status={project.get('status')})",
        flush=True,
    )

    status, body = api_request("GET", f"/project/{project_id}/version", token, user_agent)
    if status == 200:
        existing_versions = {v.get("version_number") for v in json.loads(body)}
    elif status in (401, 403, 404):
        print(
            f"[INFO] Could not list existing versions (HTTP {status}; normal for draft projects or PAT without Read versions). Proceeding to upload.",
            flush=True,
        )
        existing_versions = set()
    else:
        print(
            f"[ERROR] Failed to list existing versions (HTTP {status}): {body}",
            file=sys.stderr,
        )
        return 1

    published_count = 0
    skipped_count = 0

    for mc, game_versions, version_number, jar_name, jar_path in uploads:
        if version_number in existing_versions:
            print(f"[SKIP] {version_number} already exists on Modrinth.", flush=True)
            skipped_count += 1
            continue

        metadata = {
            "name": f"LibreHaptics {mod_version} (MC {mc})",
            "version_number": version_number,
            "changelog": changelog,
            "dependencies": [
                {"project_id": FABRIC_API_PROJECT_ID, "dependency_type": "required"},
                {"project_id": VIVECRAFT_PROJECT_ID, "dependency_type": "optional"},
            ],
            "game_versions": game_versions,
            "version_type": version_type,
            "loaders": ["fabric"],
            "featured": True,
            "project_id": project_id,
            "file_parts": ["file"],
            "primary_file": "file",
        }

        with open(jar_path, "rb") as jf:
            jar_bytes = jf.read()

        mp_body, mp_ct = build_multipart_body(metadata, "file", jar_name, jar_bytes)
        status, resp_body = api_request(
            "POST",
            "/version",
            token,
            user_agent,
            body=mp_body,
            content_type=mp_ct,
        )
        if status == 400 and "already exists" in resp_body.lower():
            print(f"[SKIP] {version_number} already exists on Modrinth.", flush=True)
            skipped_count += 1
            continue
        if status not in (200, 201):
            print(
                f"[ERROR] Failed to upload {version_number} (HTTP {status}): {resp_body}",
                file=sys.stderr,
            )
            return 1

        created = json.loads(resp_body)
        ver_id = created.get("id", "unknown")
        print(
            f"[OK] Published {version_number} (MC {mc}) -> https://modrinth.com/project/{project_slug}/version/{ver_id}",
            flush=True,
        )
        published_count += 1

    if not args.no_sync_readme and os.path.isfile(args.readme_file):
        with open(args.readme_file, "r", encoding="utf-8") as rf:
            readme_text = rf.read()
        patch_bytes = json.dumps({"body": readme_text}, ensure_ascii=False).encode("utf-8")
        status, resp_body = api_request(
            "PATCH",
            f"/project/{project_id}",
            token,
            user_agent,
            body=patch_bytes,
            content_type="application/json; charset=utf-8",
        )
        if status in (200, 204):
            print("[OK] Synced README.md to Modrinth project description.")
        elif status in (401, 403):
            print(
                "[INFO] Skipping README sync (MODRINTH_TOKEN does not include project write permission)."
            )
        else:
            print(
                f"[WARN] README sync returned HTTP {status} (non-fatal): {resp_body}",
                file=sys.stderr,
            )

    print(
        f"Modrinth publish complete: {published_count} uploaded, {skipped_count} skipped."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
