# Mixtape

This repository is public. Use fictional profiles and silent fixtures for examples, screenshots and tests. Keep `local/` ignored, including any nested Git checkout. Keep personalized builds, recordings, signing material and device data private.

- Edit shared playback and drawing code in `src/app/mixtape/y1/`. For wheel or listening behavior, start with `Player.java`, `Y1Keys.java` and `tests/ListeningSessionTest.java`. Preserve stable track IDs and paths for bookmarks.
- For catalog validation or generated assets see `stage_assets.py`, `example/catalog.tsv` and `tests/test_stage_assets.py`. The runtime also discovers audiobooks on storage.
- For desktop controls or replay use [the simulator](simulator/README.md). Keep scripted installer outcomes separate from claims about a real installation.
- Run `./tests/run.sh` with JDK 17. Report skipped Android tests if platform 29 is absent. For UI, input or shared player changes also run `python3 -B simulator/test.py` with JDK 17 on PATH. Both commands run from this root.

## Storage

Use an ignored build directory or a fresh temporary directory for generated files. Keep only reviewed source, tests and public examples. Remove successful run-owned scratch output and keep unique failures for review.

## Agent skills

For Ask Matt, use `.agents/skills/ask-matt/SKILL.md` when available. The workspace provides these shared guides locally.

### Issue tracker

Write local specs and numbered tickets under `.scratch/<feature>/`. See `docs/agents/issue-tracker.md`.

### Triage labels

Use the five standard triage states in `docs/agents/triage-labels.md`.

### Domain docs

Read [the glossary](GLOSSARY.md) and relevant decisions in `docs/adr/` when present. See `docs/agents/domain.md` for the single-context layout.
