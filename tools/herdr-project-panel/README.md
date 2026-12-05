# Herdr project panel

Install the two mod files (`main.js`, `mod.json`) into a new `jarvis-translate-project` folder under the Herdr App mods directory on the Claw. Use `herdr-app check` before opening it. Use `pane.split` with this mod and props containing the existing checkout's absolute `folder`. No global layout edits are needed.

The panel reads the repository's `docs/project-board.json`, `README.md` and `CHANGELOG.md`. It also reads a local `.project-audit.json` when available. The project board is evidence, not a second dispatcher: it does not claim tasks from Jarvis Tasks or launch agents. Decisions are saved atomically to `.project-decisions.json` in the local checkout and are scoped by recommendation ID and revision. Review, defer or reject items explicitly. A changed recommendation revision needs a fresh decision. These local decisions are not automatic permissions to change live credentials or deploy. Agents should read the decisions before implementing proposed improvements; existing verified defects remain eligible under normal admission and change controls.

The loaded mod runs the same deterministic audit every 15 minutes, with no parallel audit inside that instance. Failures surface in the QA view and a toast. It does not run once the mod/app is closed, and it does not autonomously change source or execute recommendations.

Run `python scripts/project_audit.py` from the checkout to check board consistency, source readiness and actual Python regressions. Use `--record` to save a local report. The audit reports missing device/production evidence rather than inventing passes. It consumes no AI tokens. Android instrumentation and production acceptance are distinct gates; this audit is not a substitute.
