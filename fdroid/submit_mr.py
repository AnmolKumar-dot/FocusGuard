#!/usr/bin/env python3
"""Open the F-Droid inclusion merge request for FocusGuard.

Usage:
    GITLAB_TOKEN=<token with "api" scope> python3 fdroid/submit_mr.py

The token can also be saved to ~/.config/focusguard/gitlab_token (chmod 600).
Nothing is stored by this script. It forks fdroid/fdroiddata, adds
metadata/com.focusguard.app.yml on a new branch, and opens the merge request.
"""
import datetime
import json
import os
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://gitlab.com/api/v4"
HERE = pathlib.Path(__file__).resolve().parent
RECIPE = HERE / "com.focusguard.app.yml"


def load_token():
    token = os.environ.get("GITLAB_TOKEN", "").strip()
    if token:
        return token
    path = pathlib.Path.home() / ".config" / "focusguard" / "gitlab_token"
    if path.exists():
        return path.read_text(encoding="utf-8").strip()
    sys.exit(
        "No GitLab token found. Create one with the 'api' scope at "
        "https://gitlab.com/-/user_settings/personal_access_tokens and run:\n"
        "  GITLAB_TOKEN=glpat-... python3 fdroid/submit_mr.py"
    )


TOKEN = load_token()


class ApiError(Exception):
    def __init__(self, method, path, code, body):
        self.code = code
        self.body = body
        super().__init__(f"{method} {path} -> HTTP {code}: {body[:500]}")


def call(method, path, data=None, ok=(200, 201, 202)):
    url = API + path
    body = None
    headers = {"PRIVATE-TOKEN": TOKEN, "Accept": "application/json"}
    if data is not None:
        body = json.dumps(data).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            raw = resp.read().decode("utf-8")
            code = resp.status
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        raise ApiError(method, path, e.code, raw) from None
    if code not in ok:
        raise ApiError(method, path, code, raw)
    return json.loads(raw) if raw else {}


def main():
    if not RECIPE.exists():
        sys.exit(f"Missing {RECIPE}")
    recipe = RECIPE.read_text(encoding="utf-8")

    me = call("GET", "/user")
    username = me["username"]
    print(f"Logged in to GitLab as {username}")

    upstream_path = urllib.parse.quote("fdroid/fdroiddata", safe="")
    upstream = call("GET", f"/projects/{upstream_path}")
    upstream_id = upstream["id"]
    default_branch = upstream.get("default_branch") or "master"

    fork_path = urllib.parse.quote(f"{username}/fdroiddata", safe="")
    try:
        fork = call("GET", f"/projects/{fork_path}")
    except ApiError as e:
        if e.code != 404:
            raise
        print("Forking fdroid/fdroiddata (this can take a moment)...")
        try:
            fork = call("POST", f"/projects/{upstream_id}/fork", {})
        except ApiError as e:
            if e.code not in (400, 409):
                raise
            fork = {}
        for _ in range(30):
            try:
                fork = call("GET", f"/projects/{fork_path}")
                break
            except ApiError as e:
                if e.code != 404:
                    raise
                time.sleep(3)
        else:
            sys.exit("Fork was not ready in time; try running the script again in a minute.")
    fork_id = fork["id"]
    print(f"Using fork {username}/fdroiddata (id {fork_id})")

    # A fork of fdroiddata is large; the project object can exist before its repository is ready.
    for _ in range(90):
        info = call("GET", f"/projects/{fork_id}")
        status = info.get("import_status")
        if not info.get("empty_repo", False) and status in (None, "finished", "none", ""):
            break
        time.sleep(5)
    else:
        sys.exit("Fork repository did not finish importing in time; run the script again shortly.")

    stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%d%H%M%S")
    branch = f"focusguard-com.focusguard.app-{stamp}"

    # Make sure the fork's default branch is up to date before branching.
    ref = info.get("default_branch") or default_branch
    for attempt in range(10):
        try:
            call("POST", f"/projects/{fork_id}/repository/branches", {"branch": branch, "ref": ref})
            break
        except ApiError as e:
            if e.code == 404 and attempt < 9:
                time.sleep(5)
                continue
            raise

    file_path = urllib.parse.quote("metadata/com.focusguard.app.yml", safe="")
    call(
        "POST",
        f"/projects/{fork_id}/repository/files/{file_path}",
        {
            "branch": branch,
            "content": recipe,
            "commit_message": "Add FocusGuard (com.focusguard.app) 4.0.1",
        },
    )
    print("Added metadata/com.focusguard.app.yml")

    description = (
        "New app submission: **FocusGuard** (`com.focusguard.app`)\n\n"
        "- Source code: https://github.com/AnmolKumar-dot/FocusGuard\n"
        "- License: MIT\n"
        "- Version: 4.0.1 (versionCode 8), tag `v4.0.1`\n"
        "- Release APK: https://github.com/AnmolKumar-dot/FocusGuard/releases/tag/v4.0.1\n"
        "- Issue tracker: https://github.com/AnmolKumar-dot/FocusGuard/issues\n"
        "- Categories: Productivity\n"
        "- Fastlane metadata (icon, descriptions, changelogs) is in the upstream repo.\n\n"
        "FocusGuard is a free, offline study-focus app for students. No accounts, ads, "
        "analytics, tracking or proprietary dependencies. It uses an AccessibilityService "
        "to block distracting apps, websites, Reels and Shorts during focus sessions; what is "
        "on screen is checked on the spot and never recorded or uploaded. Internet permission "
        "is only used for the optional YouTube study-channel search.\n\n"
        "The app builds from source with Gradle; the included recipe uses `gradle: yes` and "
        "`subdir: app`. Please let me know if any metadata or build adjustments are needed."
    )
    mr = call(
        "POST",
        f"/projects/{fork_id}/merge_requests",
        {
            "source_branch": branch,
            "target_branch": default_branch,
            "target_project_id": upstream_id,
            "title": "New app: FocusGuard (com.focusguard.app)",
            "description": description,
            "remove_source_branch": True,
        },
    )
    print("Merge request opened:")
    print(mr.get("web_url"))


if __name__ == "__main__":
    try:
        main()
    except ApiError as e:
        sys.exit(str(e))
