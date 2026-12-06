---
name: git-commit-push
description: Review, commit, and push completed Codex development changes to GitHub with explicit approval and a meaningful Conventional Commit history. Use when asked to prepare a commit, review changes before committing, or publish an approved development commit.
---

# Review, commit, and push

## Review before requesting approval

1. Read applicable `AGENTS.md` instructions. Identify the current branch, HEAD, and worktree status. Use `git status --short --branch --untracked-files=all`, `git diff --name-status`, and `git diff --cached --name-status` to inventory modified, added, deleted, renamed, and untracked paths. Stop if there are conflicts or a Git operation in progress. Resolve the intended branch with the user if HEAD is detached.
2. Inspect unstaged and staged diffs and the contents of candidate untracked files. Define one coherent change that explains the completed work. Exclude unrelated paths and hunks. Keep existing stages intact. If the index contains changes outside the proposal or a path mixes approved and unrelated hunks, proceed only when the intended hunks can be isolated without altering existing staged work. Otherwise stop and explain the overlap.
3. Check added content and candidate paths for secrets, credentials, local environment files, private SMS content, sensitive financial data, and generated build artifacts. Exclude them and report findings without reproducing sensitive values. Use repository-provided scanners when available. Run `git diff --check` and check the staged diff with `git diff --cached --check`. Check candidate untracked files for whitespace issues as well.
4. Run relevant documented tests when feasible and record commands, results, and omissions. Note when tests exercised unrelated worktree changes. Review any changes produced by the tests before proposing the commit.
5. Summarize the proposed paths and partial changes, exclusions, test results, target branch, and Conventional Commit message. Describe the change in terms of the functionality or engineering outcome. If proposing a push, identify the configured remote and destination branch, and account for any existing local commits that the push would publish. Request explicit approval for the commit and, separately or in the same request, for the named push. Wait for the applicable approval before acting.

## Commit the approved change

- Recheck HEAD, branch, status, and the approved diff after approval. If scope, content, or destination changed, present the revised proposal for approval.
- Treat `main`, `master`, and any repository default branch as requiring explicit authorization to commit directly. Preserve other developers' work and existing staging. Stage only approved paths, including approved deletions, or explicitly approved hunks. Avoid broad staging commands such as `git add -A`.
- Inspect the complete staged diff, confirm it matches the approved proposal and contains no prohibited material, and rerun `git diff --cached --check`. Stop if unrelated content remains staged or verification fails. Create the commit with the approved message using normal hooks and the existing author identity. If identity is missing, report the blocker.
- Verify the commit with `git rev-parse HEAD` and inspect its actual changed paths with `git show --format= --name-status HEAD`. Check for unexpected changes before pushing.

## Push and confirm the result

- Push only with explicit authorization for the verified remote branch. Confirm the remote, destination, and outgoing commits. Use an explicit non-force refspec such as `git push <remote> HEAD:refs/heads/<branch>`. If the target is ambiguous or the outgoing commits differ from the approved scope, stop and ask.
- Verify the remote branch using `git ls-remote --exit-code <remote> refs/heads/<branch>`. Compare the reported SHA with the committed SHA. If direct equality cannot be established, report the observed remote state and any verification gap.
- Stop and explain any merge conflict or rejected push. Preserve local commits and remote history. Never force push, use destructive reset commands, overwrite another developer's changes, change author identity automatically, or amend a commit without explicit approval.

## Codex Cloud

Check the environment's GitHub access guidance and the configured remote. Use the existing HTTPS proxy and platform authentication when available. Read access from `git ls-remote` does not establish push permission. Check the platform's available push permission information and report unknown access as unverified. Never assume direct push support or request credentials solely because a token variable is unset.

If direct push is unavailable, prepare a clean patch from only the approved, reviewed changes or retain the explicitly approved local commit for the supported review or merge workflow. Recheck any exported patch for sensitive content. Provide the artifact location and exact applicable local steps, such as checking and applying a diff with `git apply --check <patch>` and `git apply <patch>`, or reviewing and merging the branch from an available pull request. Obtain authorization before publishing through any alternative route. Distinguish a local commit, a pull request, and a remotely confirmed branch update.

## Commit conventions

Use `type(scope): description` or `type: description`. Example: `feat(split): implement equal and custom expense allocation`.

| Type | Use |
| --- | --- |
| `feat` | New functionality |
| `fix` | Bug fixes |
| `refactor` | Code improvements |
| `test` | Tests |
| `docs` | Documentation |
| `chore` | Configuration and maintenance |
| `ci` | CI/CD changes |

## Report the result

State the branch, proposed or actual commit message, full commit SHA if created, changed file summary, tests and results, and push status with remote confirmation when available. Include a pull request or patch reference when available and any required manual action.
