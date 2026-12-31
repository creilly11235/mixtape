# Mixtape

This repository is public. Use fictional profiles and silent fixtures for examples, screenshots and tests. Keep `local/` ignored, including any nested Git checkout. Treat a nested checkout as a separate project with its own instructions and Git index. Keep personalized builds, recordings, signing material and device data private.

- Edit shared playback and drawing code in `src/app/mixtape/y1/`. For wheel or listening behavior, start with `Player.java`, `Y1Keys.java` and `tests/ListeningSessionTest.java`. Preserve stable track IDs and paths for bookmarks.
- For catalog validation or generated assets see `stage_assets.py`, `example/catalog.tsv` and `tests/test_stage_assets.py`. The runtime also discovers audiobooks on storage.
- Before changing shared illustrations or their rendering, follow the [illustration guide](docs/illustrations.md). Use the original artwork as visual references. Keep small status and control glyphs out of large illustration slots. Get the user's approval on one representative sample before expanding a new set.
- For desktop controls or replay use [the simulator](simulator/README.md). Keep scripted installer outcomes separate from claims about a real installation.
- Run `./tests/run.sh` with JDK 17. Report skipped Android tests if platform 29 is absent. For UI, input or shared player changes also run `python3 -B simulator/test.py` with JDK 17 on PATH. Both commands run from this root.

## Storage

Use an ignored build directory or a fresh temporary directory for generated files. Keep only reviewed source, tests and public examples. Remove successful run-owned scratch output and keep unique failures for review.

## Before opening or updating a PR

For illustration changes, include the [visual review](docs/illustrations.md#review-shared-artwork) in the spec. Have an independent reviewer inspect the rendered artwork alongside the original references. A matching snapshot alone cannot establish style or likeness.

1. Test on a topic branch and commit. The implementing session must then launch the `code-review` skill locally in a fresh session. Pass the target branch, resolved merge base, candidate SHA, original request or spec and project guidance. Exclude the implementation conversation.
2. Review the full committed diff from merge base to candidate in a clean checkout at that SHA. Use a detached worktree to isolate unrelated edits. Stop and report if the base is invalid, the diff is unexpectedly empty or the reviewer is unavailable or fails.
3. Wait for both Standards and Spec. Record each result separately in private scratch with the base and head SHAs and each finding's disposition. Explain dismissals. Fix confirmed defects, retest, commit and repeat review.
4. Before opening the PR or pushing an update, recheck the head and merge base. Repeat review if either changed. Never publish with an incomplete review or unresolved blockers. Share only a repository-appropriate summary in the PR.

In a shared workspace also follow the parent guide for local integration checks.

## Agent skills

The workspace supplies optional skills and `docs/agents/` links. Standalone clones can use the defaults below. For Ask Matt, open `.agents/skills/ask-matt/SKILL.md` when installed.

### Issue tracker

Write local specs and numbered tickets under `.scratch/<feature>/`. See `docs/agents/issue-tracker.md`.

### Triage labels

For incoming issues use `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human` or `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Read [the glossary](GLOSSARY.md) and relevant decisions in `docs/adr/` when present. See `docs/agents/domain.md` for the single-context layout.
