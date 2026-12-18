# F-Droid submission

Everything F-Droid needs is prepared:

- `com.focusguard.app.yml` — the build recipe for `fdroid/fdroiddata` (`metadata/com.focusguard.app.yml`).
- `../fastlane/metadata/android/` — title, short/full description, 512×512 icon and per-version changelogs.

## Open the merge request

F-Droid accepts new apps through a merge request on GitLab. You need a GitLab account.

1. Create a personal access token with the **`api`** scope:
   https://gitlab.com/-/user_settings/personal_access_tokens
2. Either run:
   ```bash
   GITLAB_TOKEN=glpat-xxxxxxxx python3 fdroid/submit_mr.py
   ```
   or save the token once (not in the repo):
   ```bash
   mkdir -p ~/.config/focusguard
   printf '%s' 'glpat-xxxxxxxx' > ~/.config/focusguard/gitlab_token
   chmod 600 ~/.config/focusguard/gitlab_token
   python3 fdroid/submit_mr.py
   ```

The script forks `fdroid/fdroiddata`, adds `metadata/com.focusguard.app.yml` on a branch, and opens the merge request against `fdroid/fdroiddata`. It prints the merge request URL.

## After opening

- F-Droid's CI (`fdroid lint`, build check) runs on the merge request. Fix any reported issues there.
- Updates after inclusion are automatic from the `v*` tags (`AutoUpdateMode: Version`, `UpdateCheckMode: Tags ^v[0-9.]+$`), as long as `versionCode`/`versionName` in `app/build.gradle.kts` are bumped and tagged.
- Optional: add phone screenshots under `fastlane/metadata/android/en-US/images/phoneScreenshots/` to make the listing nicer. F-Droid strongly recommends screenshots but does not require them for inclusion.
