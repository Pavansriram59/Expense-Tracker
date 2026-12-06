---
name: codex-evidence-collector
description: Collect and update verifiable evidence of Codex-assisted software development by phase for a software engineering competition. Use when asked to document a phase, prepare competition evidence, or audit Codex usage, model decisions, validation, Git history, and demo artifacts.
---

# Collect phase evidence

1. Resolve the phase number, name, task scope, and acceptance criteria from the request and project records. Ask for clarification if ambiguous attribution would associate unrelated work with the phase. Use a zero-padded number in `evidence/phase-XX/` (for example, `phase-03`).
2. Read `AGENTS.md`, relevant project docs and development notes, available Codex session information, existing phase evidence, Git history and diffs, and available test, build, and CI results. Identify what was implemented and validated, the phase boundaries, and open work. If the Git range is uncertain, mark it **Not verified** and cite only changes directly attributable to the phase.
3. Identify Codex activities from session records, tool results, or other attributable sources. For each capability used, cite the task, action, outcome, and source. Git changes alone establish code history, with Codex attribution requiring separate evidence.
4. Record model and reasoning effort independently for each relevant task or session. Use actual settings from available session information or explicit user statements and label the source as session-verified or user-supplied. Mark missing values **Not verified**. Never infer settings from response style, task difficulty, or tool usage. Explain the fit of each known choice using task complexity, risk, and verification needs. Attribute a documented rationale to its source and label any retrospective assessment as such. Record changes in settings only when supported.
5. Record available validation results. Include the exact command where available, its working directory, tested revision or dirty state, outcome, and a reference to the run or log. Include test counts and exit status where available. Preserve failures, fixes, and reruns in chronological order. If running a relevant check during collection, label it as a collection-time result and record the code state tested.

## Write the evidence

Create or update all six Markdown files in `evidence/phase-XX/`.

| File | Contents |
| --- | --- |
| `SUMMARY.md` | Phase number and name, scope, implemented functionality, completion status against acceptance criteria, lifecycle stages covered, unresolved issues, and limitations. Cite the problem addressed and any supported originality claims. |
| `CODEX_USAGE.md` | Attributable Codex activities and why each capability fit the task. Cover planning, implementation, debugging, testing, review, or skills only where used. |
| `MODEL_DECISIONS.md` | Per-task or per-session model, reasoning effort, provenance, and rationale or labeled retrospective assessment. |
| `TEST_RESULTS.md` | Test, build, and manual validation commands and outcomes, source links, failures, fixes, reruns, and checks still pending. |
| `GIT_HISTORY.md` | Relevant full commit hashes and their purpose, changed file paths, and available pull request links with observed status. Label uncommitted changes and record the comparison base when verified. |
| `ARTIFACTS.md` | Available screenshots, demos, CI runs, and build logs. Cite what each artifact demonstrates and the path or link to the sanitized source. |

Create or update `evidence/README.md` as an index. Keep one row per phase with its name, completion status, and relative link to its summary. Preserve other phases when updating an entry. Add a short evidence map to the index that directs judges to records for these criteria.

| Criterion | Points | Evidence |
| --- | ---: | --- |
| Lifecycle Coverage and Depth | 30 | Phase summaries, lifecycle activities, and validation history |
| Codex Capability Use and Fit | 25 | Codex activities with concrete outcomes and fit |
| Model and Reasoning-Effort Discipline | 20 | Sourced settings and task-specific rationale |
| Working Result and Engineering Craft | 15 | Test outcomes, Git history, and demonstrable artifacts |
| Problem Worth Solving and Originality | 10 | Documented problem, intended users, and supported differentiators |

## Evidence rules

- Distinguish observed results, user-supplied claims, and planned actions. Mark unverifiable information **Not verified**. Never invent model settings, logs, screenshots, test executions, results, commits, or pull requests.
- Report passed, failed, skipped, and unrun checks separately. Use a passing result only when the intended check actually executed and its outcome is available.
- Prefer stable references over copies. Use relative paths for repository files and durable links or identifiers for external records. Include only material relevant to the engineering work.
- Redact sensitive data before storing excerpts or screenshots. Exclude secrets, tokens, private SMS content, and personal financial information from text, filenames, links, and images. Omit a reference if it would expose that material.
- Keep entries concise and source each substantive claim. Preserve verified history on reruns and update superseded status with its supporting evidence.

## Report the result

Report the phase name and completion status, evidence files created or updated, verified Codex activities, model and reasoning-effort information with provenance, tests performed and their results, missing evidence, and the next action that would most improve the phase or its evidence.
